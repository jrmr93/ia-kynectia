package com.kynectia.tv.ui.workout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeDown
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
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvExpandedMusicDialog
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import com.kynectia.tv.ui.common.tvDirKeyJump
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvLiveWorkoutState
import com.kynectia.tv.data.TvOfflineCacheStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.TvExerciseVideoPlayer
import java.util.Locale

/**
 * Función auxiliar para cálculo de 1RM según fórmula de Epley: Peso * (1 + Reps / 30)
 */
fun calculateOneRm(weightKg: Double, reps: Int): Int {
    if (weightKg <= 0.0 || reps <= 0) return 0
    if (reps == 1) return weightKg.toInt()
    return (weightKg * (1.0 + reps / 30.0)).toInt()
}

@Composable
fun TvLiveWorkoutScreen(
    athleteName: String,
    state: TvLiveWorkoutState,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    isStandalone: Boolean = false,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit = {},
    onDiscardWorkout: () -> Unit = {},
    onLogSet: () -> Unit = {},
    onAddSet: () -> Unit = {},
    onIncreaseWeight: () -> Unit = {},
    onDecreaseWeight: () -> Unit = {},
    onIncreaseReps: () -> Unit = {},
    onDecreaseReps: () -> Unit = {},
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {}
) {
    var showExerciseGuideDialog by remember(state.exerciseName) { mutableStateOf(false) }
    var showMusicDialog by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }
    val rotateFocusRequester = remember { FocusRequester() }
    val primaryActionFocusRequester = remember { FocusRequester() }
    var keepRotateFocusTick by remember { mutableIntStateOf(0) }
    val handleRotateClick: () -> Unit = {
        keepRotateFocusTick++
        onRotateScreen()
    }
    val hasLiveModal = showExerciseGuideDialog || showMusicDialog || showFinishDialog
    var hadLiveModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(hasLiveModal, orientationMode) {
        if (hasLiveModal) {
            hadLiveModalOpen = true
        } else if (hadLiveModalOpen || keepRotateFocusTick == 0) {
            hadLiveModalOpen = false
            kotlinx.coroutines.delay(150)
            try { primaryActionFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }
    LaunchedEffect(orientationMode, keepRotateFocusTick) {
        if (keepRotateFocusTick > 0) {
            kotlinx.coroutines.delay(90)
            try { rotateFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    val isCristal = TvThemeManager.selectedVisualTheme == TvVisualTheme.CRISTAL

    Box(modifier = Modifier.fillMaxSize()) {
        if (isCristal) {
            TvCristalWorkoutContent(
                athleteName = athleteName,
                state = state,
                orientationMode = orientationMode,
                isSoundEnabled = isSoundEnabled,
                isStandalone = isStandalone,
                onRotateScreen = handleRotateClick,
                rotateFocusRequester = rotateFocusRequester,
                primaryActionFocusRequester = primaryActionFocusRequester,
                onToggleSound = onToggleSound,
                onTogglePause = onTogglePause,
                onSkipRest = onSkipRest,
                onNextExercise = onNextExercise,
                onPrevExercise = onPrevExercise,
                onDisconnect = onDisconnect,
                onFinishWorkout = { showFinishDialog = true },
                onLogSet = onLogSet,
                onAddSet = onAddSet,
                onIncreaseWeight = onIncreaseWeight,
                onDecreaseWeight = onDecreaseWeight,
                onIncreaseReps = onIncreaseReps,
                onDecreaseReps = onDecreaseReps,
                onIncreaseRest = onIncreaseRest,
                onDecreaseRest = onDecreaseRest,
                onSelectSet = onSelectSet,
                onOpenExerciseGuide = { showExerciseGuideDialog = true },
                onOpenMusicControl = { showMusicDialog = true }
            )
        } else if (orientationMode.isVerticalLayout) {
            TvLiveWorkoutVerticalContent(
                athleteName = athleteName,
                state = state,
                orientationMode = orientationMode,
                isSoundEnabled = isSoundEnabled,
                isStandalone = isStandalone,
                onRotateScreen = handleRotateClick,
                rotateFocusRequester = rotateFocusRequester,
                primaryActionFocusRequester = primaryActionFocusRequester,
                onToggleSound = onToggleSound,
                onTogglePause = onTogglePause,
                onSkipRest = onSkipRest,
                onNextExercise = onNextExercise,
                onPrevExercise = onPrevExercise,
                onDisconnect = onDisconnect,
                onFinishWorkout = { showFinishDialog = true },
                onLogSet = onLogSet,
                onAddSet = onAddSet,
                onIncreaseWeight = onIncreaseWeight,
                onDecreaseWeight = onDecreaseWeight,
                onIncreaseReps = onIncreaseReps,
                onDecreaseReps = onDecreaseReps,
                onIncreaseRest = onIncreaseRest,
                onDecreaseRest = onDecreaseRest,
                onSelectSet = onSelectSet,
                onOpenExerciseGuide = { showExerciseGuideDialog = true },
                onOpenMusicControl = { showMusicDialog = true }
            )
        } else {
            TvLiveWorkoutHorizontalContent(
                athleteName = athleteName,
                state = state,
                orientationMode = orientationMode,
                isSoundEnabled = isSoundEnabled,
                isStandalone = isStandalone,
                onRotateScreen = handleRotateClick,
                rotateFocusRequester = rotateFocusRequester,
                primaryActionFocusRequester = primaryActionFocusRequester,
                onToggleSound = onToggleSound,
                onTogglePause = onTogglePause,
                onSkipRest = onSkipRest,
                onNextExercise = onNextExercise,
                onPrevExercise = onPrevExercise,
                onDisconnect = onDisconnect,
                onFinishWorkout = { showFinishDialog = true },
                onLogSet = onLogSet,
                onAddSet = onAddSet,
                onIncreaseWeight = onIncreaseWeight,
                onDecreaseWeight = onDecreaseWeight,
                onIncreaseReps = onIncreaseReps,
                onDecreaseReps = onDecreaseReps,
                onIncreaseRest = onIncreaseRest,
                onDecreaseRest = onDecreaseRest,
                onSelectSet = onSelectSet,
                onOpenExerciseGuide = { showExerciseGuideDialog = true },
                onOpenMusicControl = { showMusicDialog = true }
            )
        }

        if (showMusicDialog) {
            TvExpandedMusicDialog(
                onDismiss = { showMusicDialog = false }
            )
        }

        if (showFinishDialog) {
            TvFinishWorkoutDialog(
                routineName = state.routineName.ifBlank { "Entrenamiento" },
                onSaveAndFinish = {
                    showFinishDialog = false
                    onFinishWorkout()
                },
                onDiscardWithoutSaving = {
                    showFinishDialog = false
                    onDiscardWorkout()
                },
                onDismiss = { showFinishDialog = false }
            )
        }

        if (showExerciseGuideDialog) {
            val subscription by TvTrainingRepository.userSubscription.collectAsState()
            val isLocalOnly = TvTrainingRepository.isLocalOnlyMode.value
            val cachedMatch = remember(state.exerciseName) {
                TvOfflineCacheStorage.getCachedExercises()?.find {
                    it.name.equals(state.exerciseName, ignoreCase = true)
                }
            }
            val effectiveInstructions = state.executionInstructions?.takeIf { it.isNotBlank() }
                ?: cachedMatch?.execution_instructions?.takeIf { it.isNotBlank() }
            val effectiveSafety = state.safetyRecommendations?.takeIf { it.isNotBlank() }
                ?: cachedMatch?.safety_recommendations?.takeIf { it.isNotBlank() }

            TvExerciseGuideDialog(
                exerciseName = state.exerciseName,
                instructions = effectiveInstructions,
                safetyRecommendations = effectiveSafety,
                allowInstructions = isLocalOnly || subscription.features.allowInstructions,
                allowSafety = isLocalOnly || subscription.features.allowSafetyRecommendations,
                planName = subscription.planName,
                isVertical = orientationMode.isVerticalLayout,
                onDismiss = { showExerciseGuideDialog = false }
            )
        }
    }
}

/**
 * DISEÑO HORIZONTAL (16:9 tradicional para TV estándar)
 */
@Composable
private fun TvLiveWorkoutHorizontalContent(
    athleteName: String,
    state: TvLiveWorkoutState,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    isStandalone: Boolean = false,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester = remember { FocusRequester() },
    primaryActionFocusRequester: FocusRequester = remember { FocusRequester() },
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit = {},
    onDiscardWorkout: () -> Unit = {},
    onLogSet: () -> Unit = {},
    onAddSet: () -> Unit = {},
    onIncreaseWeight: () -> Unit = {},
    onDecreaseWeight: () -> Unit = {},
    onIncreaseReps: () -> Unit = {},
    onDecreaseReps: () -> Unit = {},
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {},
    onOpenExerciseGuide: () -> Unit = {},
    onOpenMusicControl: () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val calculatedOneRm = remember(state.weightKg, state.reps) {
        calculateOneRm(state.weightKg, state.reps)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // TOP HEADER BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = IconBadgeBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.FitnessCenter,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = state.routineName.ifBlank { "RUTINA EN VIVO" }.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "ATLETA: ${athleteName.uppercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = CianTech,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Indicador de estado y cronómetro total
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Live Badge
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (state.isPaused) Color(0x22F59E0B) else Color(0x1F00E5A3),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (state.isPaused) WarningAmber.copy(alpha = 0.6f) else SuccessGreen.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.padding(end = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (state.isPaused) WarningAmber else SuccessGreen.copy(alpha = pulseAlpha))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.isPaused) "EN PAUSA" else "EN VIVO",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = if (state.isPaused) WarningAmber else SuccessGreen,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Total Workout Timer Pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = DarkSurfaceVariant,
                    border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Timer,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val mins = state.elapsedWorkoutSeconds / 60
                        val secs = state.elapsedWorkoutSeconds % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // MAIN CONTENT AREA (Split Left / Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // LEFT COLUMN: Ejercicio actual, Video/Imagen y Barra de Segmentos
            Card(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Cabecera del ejercicio con orden y 1RM
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DarkSurfaceVariant
                        ) {
                            Text(
                                text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${state.totalExercises.coerceAtLeast(1)}",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Black,
                                color = TextSecondary,
                                letterSpacing = 1.sp
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0E2136)
                            ) {
                                Text(
                                    text = "SERIES: ${state.totalSets}",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CianTech
                                )
                            }
                        }
                    }

                    Text(
                        text = state.exerciseName.ifBlank { "Preparando ejercicio..." },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                    TvExerciseEnglishSubtitle(
                        exerciseName = state.exerciseName,
                        exerciseNameEn = state.exerciseNameEn,
                        glassStyle = false,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    TvEquipmentBadge(
                        exerciseName = state.exerciseName,
                        equipmentNames = state.equipmentNames,
                        glassStyle = false,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    // Video / Imagen (seleccionable con mando D-Pad para abrir instrucciones y recomendaciones)
                    var isHorizontalVideoFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = onOpenExerciseGuide,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .onFocusChanged { isHorizontalVideoFocused = it.isFocused },
                        shape = RoundedCornerShape(16.dp),
                        color = DarkSurfaceVariant,
                        border = BorderStroke(
                            width = if (isHorizontalVideoFocused) 3.dp else 1.dp,
                            color = if (isHorizontalVideoFocused) CianTech else DarkBorder
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                        val subscription by TvTrainingRepository.userSubscription.collectAsState()
                        val allowVideo = TvTrainingRepository.isLocalOnlyMode.value || subscription.features.allowVideoPlayback
                        val resolvedVideoUrl = TvApiClient.resolveMediaUrl(state.demoVideoUrl)
                        val resolvedImageUrl = TvApiClient.resolveMediaUrl(state.demoImageUrl)

                        if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
                            TvExerciseVideoPlayer(
                                videoUrl = resolvedVideoUrl,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 16.dp
                            )
                        } else if (!resolvedImageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = resolvedImageUrl,
                                contentDescription = state.exerciseName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (!resolvedVideoUrl.isNullOrBlank() && !allowVideo) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(10.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xD908142C)
                                ) {
                                    Text(
                                        text = "Video no incluido en ${subscription.planName}",
                                        color = Blanco,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.FitnessCenter,
                                    contentDescription = null,
                                    tint = TextSecondary.copy(alpha = 0.5f),
                                    modifier = Modifier.size(60.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Demostración en Pantalla",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }

                        // Etiqueta indicadora para abrir instrucciones y tips con el mando
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = if (isHorizontalVideoFocused) KynectiaLime else Color(0xCC08142C),
                            border = BorderStroke(1.dp, if (isHorizontalVideoFocused) Blanco else CianTech.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = if (isHorizontalVideoFocused) Blanco else CianTech,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isHorizontalVideoFocused) "OK • Ver instrucciones y tips" else "Instrucciones y tips",
                                    color = Blanco,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // INDICADOR DE SEGMENTOS DE LA RUTINA (Como en móvil)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Progreso de ejercicios",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            val progressPct = if (state.totalExercises > 0) {
                                (((state.currentExerciseIndex + 1).toFloat() / state.totalExercises) * 100).toInt()
                            } else 0
                            Text(
                                text = "$progressPct%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KynectiaBlueLight
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        TvExerciseSegmentsIndicator(
                            totalExercises = state.totalExercises,
                            currentIndex = state.currentExerciseIndex
                        )
                    }
                }
            }

            // RIGHT COLUMN: Modo Descanso o Métricas Activas + Tabla de Series
            Card(
                modifier = Modifier
                    .weight(1.0f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (state.isResting) RestCardBg else DarkSurface
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.5.dp,
                    if (state.isResting) CianTech.copy(alpha = 0.65f) else DarkBorder
                )
            ) {
                if (state.isResting) {
                    TvRestModeContent(
                        restRemaining = state.restSecondsRemaining,
                        restTotal = state.restSecondsTotal,
                        nextSet = state.currentSetNumber,
                        totalSets = state.totalSets,
                        completedSetsCount = state.completedSetsCount,
                        completedSetNumbers = state.completedSetNumbers,
                        weightKg = state.weightKg,
                        reps = state.reps,
                        onIncreaseRest = onIncreaseRest,
                        onDecreaseRest = onDecreaseRest,
                        onSkipRest = onSkipRest,
                        onSelectSet = onSelectSet
                    )
                } else {
                    TvActiveSetContent(
                        currentSet = state.currentSetNumber,
                        totalSets = state.totalSets,
                        completedSetsCount = state.completedSetsCount,
                        completedSetNumbers = state.completedSetNumbers,
                        reps = state.reps,
                        weightKg = state.weightKg,
                        restSeconds = state.restSecondsTotal,
                        oneRm = calculatedOneRm,
                        onIncreaseWeight = onIncreaseWeight,
                        onDecreaseWeight = onDecreaseWeight,
                        onIncreaseReps = onIncreaseReps,
                        onDecreaseReps = onDecreaseReps,
                        onIncreaseRest = onIncreaseRest,
                        onDecreaseRest = onDecreaseRest,
                        onSelectSet = onSelectSet
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // BARRA INFERIOR DE CONTROL REMOTO Y ROTACIÓN
        TvRemoteControlBar(
            isPaused = state.isPaused,
            isResting = state.isResting,
            isSoundEnabled = isSoundEnabled,
            orientationLabel = orientationMode.label,
            isStandalone = isStandalone,
            onTogglePause = onTogglePause,
            onSkipRest = onSkipRest,
            onNextExercise = onNextExercise,
            onPrevExercise = onPrevExercise,
            onRotateScreen = onRotateScreen,
            rotateFocusRequester = rotateFocusRequester,
            primaryActionFocusRequester = primaryActionFocusRequester,
            onToggleSound = onToggleSound,
            onDisconnect = onDisconnect,
            onFinishWorkout = onFinishWorkout,
            onLogSet = onLogSet,
            onAddSet = onAddSet,
            onOpenMusicControl = onOpenMusicControl
        )
    }
}

/**
 * DISEÑO VERTICAL (Adaptado para pantallas montadas verticalmente 9:16 y smart mirrors)
 */
@Composable
private fun TvLiveWorkoutVerticalContent(
    athleteName: String,
    state: TvLiveWorkoutState,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    isStandalone: Boolean = false,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester = remember { FocusRequester() },
    primaryActionFocusRequester: FocusRequester = remember { FocusRequester() },
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit = {},
    onDiscardWorkout: () -> Unit = {},
    onLogSet: () -> Unit = {},
    onAddSet: () -> Unit = {},
    onIncreaseWeight: () -> Unit = {},
    onDecreaseWeight: () -> Unit = {},
    onIncreaseReps: () -> Unit = {},
    onDecreaseReps: () -> Unit = {},
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {},
    onOpenExerciseGuide: () -> Unit = {},
    onOpenMusicControl: () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_vertical")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val calculatedOneRm = remember(state.weightKg, state.reps) {
        calculateOneRm(state.weightKg, state.reps)
    }

    // Relación de aspecto del video actual (por defecto 16:9) para mostrar el ancho completo sin recortar lados ni añadir franjas negras
    var videoAspectRatio by remember(state.demoVideoUrl) { mutableFloatStateOf(16f / 9f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        val isTallPortrait = maxHeight > maxWidth

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isTallPortrait) 8.dp else 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. HEADER VERTICAL (100% ANCHO)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = IconBadgeBg,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.35f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = CianTech,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = state.routineName.ifBlank { "RUTINA EN VIVO" }.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ATLETA: ${athleteName.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = KynectiaLime,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (calculatedOneRm > 0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = IconBadgeBg,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = "1RM: $calculatedOneRm kg",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KynectiaBlueLight,
                                fontSize = 9.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DarkSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isPaused) KynectiaOrange else KynectiaLime.copy(alpha = pulseAlpha))
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (state.isPaused) "PAUSA" else "VIVO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = if (state.isPaused) KynectiaOrange else KynectiaLime,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DarkSurfaceVariant
                    ) {
                        val mins = state.elapsedWorkoutSeconds / 60
                        val secs = state.elapsedWorkoutSeconds % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            val subscription by TvTrainingRepository.userSubscription.collectAsState()
            val allowVideo = TvTrainingRepository.isLocalOnlyMode.value || subscription.features.allowVideoPlayback
            val resolvedVideoUrl = TvApiClient.resolveMediaUrl(state.demoVideoUrl)
            val resolvedImageUrl = TvApiClient.resolveMediaUrl(state.demoImageUrl)
            val clampedRatio = videoAspectRatio.coerceIn(1.25f, 2.0f)

            // 2. TARJETA PRINCIPAL DEL EJERCICIO CON VIDEO SIN RECORTE LATERAL NI FRANJAS NEGRAS
            if (isTallPortrait) {
                // Modos Vertical 90° / 270° (pantalla alta 540x960dp): el video ocupa todo el ancho respetando su proporción 16:9
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = DarkSurfaceVariant
                            ) {
                                Text(
                                    text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${state.totalExercises.coerceAtLeast(1)}",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = TextSecondary,
                                    fontSize = 9.sp
                                )
                            }

                            Text(
                                text = "SERIES: ${state.totalSets}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextMuted,
                                fontSize = 9.sp
                            )
                        }

                        Text(
                            text = state.exerciseName.ifBlank { "Preparando ejercicio..." },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        TvExerciseEnglishSubtitle(
                            exerciseName = state.exerciseName,
                            exerciseNameEn = state.exerciseNameEn,
                            glassStyle = false,
                            compact = true
                        )
                        TvEquipmentBadge(
                            exerciseName = state.exerciseName,
                            equipmentNames = state.equipmentNames,
                            glassStyle = false,
                            compact = true
                        )

                        // Contenedor de video con relación exacta (16:9) -> 100% del ancho visible sin franjas negras
                        var isVerticalVideoFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = onOpenExerciseGuide,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(clampedRatio)
                                .onFocusChanged { isVerticalVideoFocused = it.isFocused },
                            shape = RoundedCornerShape(10.dp),
                            color = DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (isVerticalVideoFocused) 3.dp else 1.dp,
                                color = if (isVerticalVideoFocused) CianTech else DarkBorder
                            )
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                            if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
                                TvExerciseVideoPlayer(
                                    videoUrl = resolvedVideoUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 10.dp,
                                    onVideoAspectRatioChanged = { ratio -> videoAspectRatio = ratio }
                                )
                            } else if (!resolvedImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = resolvedImageUrl,
                                    contentDescription = state.exerciseName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.FitnessCenter,
                                        contentDescription = null,
                                        tint = KynectiaLime.copy(alpha = 0.6f),
                                        modifier = Modifier.size(50.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Demostración del Ejercicio",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TextMuted
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = if (isVerticalVideoFocused) KynectiaLime else Color(0xCC08142C),
                                border = BorderStroke(1.dp, if (isVerticalVideoFocused) Blanco else CianTech.copy(alpha = 0.7f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, tint = if (isVerticalVideoFocused) Blanco else CianTech, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = if (isVerticalVideoFocused) "OK • Ver tips" else "Tips",
                                        color = Blanco,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            }
                        }

                        TvExerciseSegmentsIndicator(
                            totalExercises = state.totalExercises,
                            currentIndex = state.currentExerciseIndex
                        )
                    }
                }
            } else {
                // Modo Vertical Completa sobre pantalla 16:9 (960x540dp): equilibrado para mostrar video + series/reps/peso amplios
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1.35f),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var isCompactVideoFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = onOpenExerciseGuide,
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(clampedRatio)
                                .onFocusChanged { isCompactVideoFocused = it.isFocused },
                            shape = RoundedCornerShape(10.dp),
                            color = DarkSurfaceVariant,
                            border = BorderStroke(
                                width = if (isCompactVideoFocused) 3.dp else 1.dp,
                                color = if (isCompactVideoFocused) CianTech else DarkBorder
                            )
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                            if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
                                TvExerciseVideoPlayer(
                                    videoUrl = resolvedVideoUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 10.dp,
                                    onVideoAspectRatioChanged = { ratio -> videoAspectRatio = ratio }
                                )
                            } else if (!resolvedImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = resolvedImageUrl,
                                    contentDescription = state.exerciseName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    Icons.Default.FitnessCenter,
                                    contentDescription = null,
                                    tint = KynectiaLime.copy(alpha = 0.6f),
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = if (isCompactVideoFocused) KynectiaLime else Color(0xCC08142C),
                                border = BorderStroke(1.dp, if (isCompactVideoFocused) Blanco else CianTech.copy(alpha = 0.7f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, tint = if (isCompactVideoFocused) Blanco else CianTech, modifier = Modifier.size(11.dp))
                                    Text(
                                        text = if (isCompactVideoFocused) "OK • Tips" else "Tips",
                                        color = Blanco,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = DarkSurfaceVariant
                                    ) {
                                        Text(
                                            text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${state.totalExercises.coerceAtLeast(1)}",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Black,
                                            color = TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF102438)
                                    ) {
                                        Text(
                                            text = "SERIES: ${state.totalSets}",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Black,
                                            color = CianTech,
                                            fontSize = 10.sp
                                        )
                                    }
                                }

                                Text(
                                    text = state.exerciseName.ifBlank { "Preparando ejercicio..." },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TvExerciseEnglishSubtitle(
                                    exerciseName = state.exerciseName,
                                    exerciseNameEn = state.exerciseNameEn,
                                    glassStyle = false,
                                    compact = true
                                )
                                TvEquipmentBadge(
                                    exerciseName = state.exerciseName,
                                    equipmentNames = state.equipmentNames,
                                    glassStyle = false,
                                    compact = true
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SubtleTileBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Timelapse,
                                            contentDescription = null,
                                            tint = KynectiaBlueLight,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Cadencia 3-1-1-0: bajada controlada • pausa • empuje",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                TvExerciseSegmentsIndicator(
                                    totalExercises = state.totalExercises,
                                    currentIndex = state.currentExerciseIndex
                                )
                            }
                        }
                    }
                }
            }

            // 3. TARJETA DE DESCANSO O MÉTRICAS ACTIVAS
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (isTallPortrait) 1f else 1.35f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (state.isResting) RestCardBg else DarkSurface
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.5.dp,
                    if (state.isResting) CianTech.copy(alpha = 0.65f) else DarkBorder
                )
            ) {
                if (state.isResting) {
                    TvRestModeVerticalContent(
                        restRemaining = state.restSecondsRemaining,
                        restTotal = state.restSecondsTotal,
                        nextSet = state.currentSetNumber,
                        totalSets = state.totalSets,
                        completedSetsCount = state.completedSetsCount,
                        completedSetNumbers = state.completedSetNumbers,
                        onIncreaseRest = onIncreaseRest,
                        onDecreaseRest = onDecreaseRest,
                        onSkipRest = onSkipRest,
                        onSelectSet = onSelectSet
                    )
                } else {
                    TvActiveSetVerticalContent(
                        currentSet = state.currentSetNumber,
                        totalSets = state.totalSets,
                        completedSetsCount = state.completedSetsCount,
                        completedSetNumbers = state.completedSetNumbers,
                        reps = state.reps,
                        weightKg = state.weightKg,
                        restSeconds = state.restSecondsTotal,
                        oneRm = calculatedOneRm,
                        onIncreaseWeight = onIncreaseWeight,
                        onDecreaseWeight = onDecreaseWeight,
                        onIncreaseReps = onIncreaseReps,
                        onDecreaseReps = onDecreaseReps,
                        onIncreaseRest = onIncreaseRest,
                        onDecreaseRest = onDecreaseRest,
                        onSelectSet = onSelectSet
                    )
                }
            }

            // 4. BARRA DE CONTROL REMOTO (2 filas en vertical alto, 1 fila elegante en Vertical Completa 16:9)
            TvRemoteControlBar(
                isPaused = state.isPaused,
                isResting = state.isResting,
                isSoundEnabled = isSoundEnabled,
                orientationLabel = orientationMode.label,
                isStandalone = isStandalone,
                onTogglePause = onTogglePause,
                onSkipRest = onSkipRest,
                onNextExercise = onNextExercise,
                onPrevExercise = onPrevExercise,
                onRotateScreen = onRotateScreen,
                rotateFocusRequester = rotateFocusRequester,
                onToggleSound = onToggleSound,
                onDisconnect = onDisconnect,
                onFinishWorkout = onFinishWorkout,
                onLogSet = onLogSet,
                onAddSet = onAddSet,
                onOpenMusicControl = onOpenMusicControl,
                isCompact = isTallPortrait
            )
        }
    }
}

/**
 * COMPONENTE: Barra de segmentos horizontales de ejercicios
 */
@Composable
fun TvExerciseSegmentsIndicator(
    totalExercises: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier
) {
    val total = maxOf(1, totalExercises)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (i in 0 until total) {
            val isActive = i == currentIndex
            val isCompleted = i < currentIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        when {
                            isActive -> KynectiaBlueLight
                            isCompleted -> KynectiaLime
                            else -> Color(0x35FFFFFF)
                        }
                    )
            )
        }
    }
}

/**
 * BOTÓN DE AJUSTE PARA CONTROL REMOTO DE TV (PESO Y REPETICIONES)
 */
@Composable
fun TvAdjustButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (isFocused) KynectiaBlueLight else DarkSurface,
        border = androidx.compose.foundation.BorderStroke(
            1.5.dp,
            if (isFocused) Color.White else DarkBorder
        ),
        modifier = modifier
            .size(34.dp)
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = if (isFocused) Color.Black else TextPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * COMPONENTE: Visualizador de series del ejercicio
 */
private fun formatTvRestTime(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

@Composable
fun TvSetsTracker(
    totalSets: Int,
    currentSet: Int,
    completedSetsCount: Int = 0,
    completedSetNumbers: List<Int> = emptyList(),
    weightKg: Double,
    reps: Int,
    isResting: Boolean,
    isCompact: Boolean = false,
    onSelectSet: (Int) -> Unit = {}
) {
    val count = maxOf(1, totalSets)
    val effectiveCompleted = if (completedSetsCount > 0) {
        completedSetsCount
    } else {
        (currentSet - 1).coerceAtLeast(0)
    }

    @Composable
    fun SetChip(s: Int, modifier: Modifier) {
        var isFocused by remember { mutableStateOf(false) }
        val isCompleted = if (completedSetNumbers.isNotEmpty()) {
            completedSetNumbers.contains(s)
        } else {
            s <= effectiveCompleted
        }
        val isCurrent = s == currentSet.coerceIn(1, count)

        val borderColor = when {
            isFocused -> Color.White
            isCurrent -> CianTech
            isCompleted -> SuccessGreen.copy(alpha = 0.65f)
            else -> DarkBorder
        }
        val bgColor = when {
            isFocused -> KynectiaBlue
            isCurrent -> Color(0xFF0D2238)
            isCompleted -> Color(0xFF0B241E)
            else -> DarkSurfaceVariant
        }

        Surface(
            onClick = { onSelectSet(s) },
            modifier = modifier.onFocusChanged { isFocused = it.isFocused },
            shape = RoundedCornerShape(10.dp),
            color = bgColor,
            border = androidx.compose.foundation.BorderStroke(if (isFocused || isCurrent) 2.dp else 1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = if (isCompact) 4.dp else 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "S$s",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = if (isFocused) Color.White else if (isCurrent) CianTech else if (isCompleted) SuccessGreen else TextSecondary,
                        fontSize = if (isCompact) 10.sp else 11.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (isCompleted) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = if (isFocused) Color.White else SuccessGreen,
                            modifier = Modifier.size(if (isCompact) 10.dp else 12.dp)
                        )
                    }
                }
                if (!isCompact) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isFocused && isCompleted) "Repetir" else if (weightKg > 0) "${weightKg.toInt()}kg" else "-",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isFocused) Color.White else if (isCurrent) TextPrimary else TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "$reps reps",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFocused) Color.White else if (isCurrent) CianTech else TextMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    if (count <= 5) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp)
        ) {
            for (s in 1..count) {
                SetChip(s = s, modifier = Modifier.weight(1f))
            }
        }
    } else {
        val listState = rememberLazyListState()
        LaunchedEffect(currentSet, count) {
            val idx = (currentSet - 1).coerceIn(0, count - 1)
            listState.animateScrollToItem(idx)
        }
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp)
        ) {
            items(count) { idx ->
                SetChip(
                    s = idx + 1,
                    modifier = Modifier.width(if (isCompact) 54.dp else 72.dp)
                )
            }
        }
    }
}

/**
 * CONTENIDO DE SERIE ACTIVA - HORIZONTAL
 */
@Composable
private fun TvActiveSetContent(
    currentSet: Int,
    totalSets: Int,
    completedSetsCount: Int = 0,
    completedSetNumbers: List<Int> = emptyList(),
    reps: Int,
    weightKg: Double,
    restSeconds: Int = 60,
    oneRm: Int,
    onIncreaseWeight: () -> Unit = {},
    onDecreaseWeight: () -> Unit = {},
    onIncreaseReps: () -> Unit = {},
    onDecreaseReps: () -> Unit = {},
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // SERIE ACTUAL
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DarkSurfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "SERIE ACTUAL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = TextSecondary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "$currentSet / $totalSets",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = KynectiaLime
                    )
                }

                if (oneRm > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = IconBadgeBg,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF22344A))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "1RM ESTIMADO",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Text(
                                text = "$oneRm kg",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = KynectiaBlueLight
                            )
                        }
                    }
                }
            }
        }

        // CARDS REPS, CARGA Y DESCANSO (TODOS EDITABLES CON CONTROL REMOTO)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "REPS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseReps, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$reps",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseReps, modifier = Modifier.size(30.dp))
                    }
                    Text(
                        text = "±1 rep",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1.15f),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "CARGA (KG)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseWeight, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (weightKg > 0) String.format(Locale.US, "%.1f", weightKg) else "0.0",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Black,
                            color = KynectiaOrange,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseWeight, modifier = Modifier.size(30.dp))
                    }
                    Text(
                        text = "±2.5 kg",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1.1f),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "DESCANSO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CianTech,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseRest, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = formatTvRestTime(restSeconds),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseRest, modifier = Modifier.size(30.dp))
                    }
                    Text(
                        text = "±15 seg",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // TABLA DE SERIES SELECCIONABLES / REPETIBLES
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Series (pulsa OK en S1..S$totalSets para elegir o repetir)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            TvSetsTracker(
                totalSets = totalSets,
                currentSet = currentSet,
                completedSetsCount = completedSetsCount,
                completedSetNumbers = completedSetNumbers,
                weightKg = weightKg,
                reps = reps,
                isResting = false,
                onSelectSet = onSelectSet
            )
        }

        // BANNER DE CADENCIA & TEMPO
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SubtleTileBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Timelapse,
                    contentDescription = null,
                    tint = KynectiaBlueLight,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Cadencia 3-1-1-0: 3s bajada excéntrica • 1s pausa isométrica • 1s empuje concéntrico.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * CONTENIDO DE SERIE ACTIVA - VERTICAL
 */
@Composable
private fun TvActiveSetVerticalContent(
    currentSet: Int,
    totalSets: Int,
    completedSetsCount: Int = 0,
    completedSetNumbers: List<Int> = emptyList(),
    reps: Int,
    weightKg: Double,
    restSeconds: Int = 60,
    oneRm: Int,
    onIncreaseWeight: () -> Unit = {},
    onDecreaseWeight: () -> Unit = {},
    onIncreaseReps: () -> Unit = {},
    onDecreaseReps: () -> Unit = {},
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. SERIE
            Card(
                modifier = Modifier
                    .weight(0.75f)
                    .fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "SERIE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        fontSize = 9.sp
                    )
                    Text(
                        text = "$currentSet/$totalSets",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = KynectiaLime
                    )
                }
            }

            // 2. REPS
            Card(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "REPS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        fontSize = 9.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseReps, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$reps",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseReps, modifier = Modifier.size(24.dp))
                    }
                }
            }

            // 3. CARGA
            Card(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "CARGA (KG)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        fontSize = 9.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseWeight, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (weightKg > 0) String.format(Locale.US, "%.1f", weightKg) else "0.0",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Black,
                            color = KynectiaOrange,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseWeight, modifier = Modifier.size(24.dp))
                    }
                }
            }

            // 4. DESCANSO EDITABLE
            Card(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "DESCANSO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CianTech,
                        fontSize = 9.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TvAdjustButton(text = "-", onClick = onDecreaseRest, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = formatTvRestTime(restSeconds),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        TvAdjustButton(text = "+", onClick = onIncreaseRest, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Seguimiento seleccionable / repetible de series
        TvSetsTracker(
            totalSets = totalSets,
            currentSet = currentSet,
            completedSetsCount = completedSetsCount,
            completedSetNumbers = completedSetNumbers,
            weightKg = weightKg,
            reps = reps,
            isResting = false,
            isCompact = true,
            onSelectSet = onSelectSet
        )
    }
}

/**
 * CONTENIDO DE MODO DESCANSO - HORIZONTAL (ANILLO + CONTROLES -15s / +15s / SALTAR + SERIES SELECCIONABLES)
 */
@Composable
private fun TvRestModeContent(
    restRemaining: Int,
    restTotal: Int,
    nextSet: Int,
    totalSets: Int,
    completedSetsCount: Int = 0,
    completedSetNumbers: List<Int> = emptyList(),
    weightKg: Double,
    reps: Int,
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSkipRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {}
) {
    val progress = if (restTotal > 0) {
        (restRemaining.toFloat() / restTotal).coerceIn(0f, 1f)
    } else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 350, easing = LinearEasing),
        label = "restProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF0C243D),
            border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.HourglassBottom,
                    contentDescription = null,
                    tint = CianTech,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "TIEMPO DE RECUPERACIÓN",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    letterSpacing = 1.sp
                )
            }
        }

        // Anillo de Cuenta Regresiva Amplio y Legible
        Box(
            modifier = Modifier.size(165.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 14.dp.toPx()
                val radius = (size.minDimension - strokeWidth) / 2
                val centerOffset = Offset(size.width / 2, size.height / 2)

                drawCircle(
                    color = Color(0xFF0F1E30),
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = strokeWidth)
                )

                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(AzulElectrico, CianTech, AzulElectrico)
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = Offset(centerOffset.x - radius, centerOffset.y - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = formatTvRestTime(restRemaining),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 38.sp),
                    fontWeight = FontWeight.Black,
                    color = KynectiaLime
                )
                Text(
                    text = "DESCANSO",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    letterSpacing = 1.sp
                )
            }
        }

        // Controles en vivo mientras corre el descanso (-15s / +15s / Saltar)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvRemoteActionButton(
                icon = Icons.Default.Remove,
                label = "-15s",
                compact = true,
                onClick = onDecreaseRest,
                modifier = Modifier.weight(1f)
            )
            TvRemoteActionButton(
                icon = Icons.Default.Add,
                label = "+15s",
                compact = true,
                contentColor = CianTech,
                onClick = onIncreaseRest,
                modifier = Modifier.weight(1f)
            )
            TvRemoteActionButton(
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                label = "Saltar",
                isPrimary = true,
                compact = true,
                onClick = onSkipRest,
                modifier = Modifier.weight(1.1f)
            )
        }

        // Seguimiento de series en descanso (seleccionable si se registró por error)
        TvSetsTracker(
            totalSets = totalSets,
            currentSet = nextSet,
            completedSetsCount = completedSetsCount,
            completedSetNumbers = completedSetNumbers,
            weightKg = weightKg,
            reps = reps,
            isResting = true,
            isCompact = true,
            onSelectSet = onSelectSet
        )
    }
}

/**
 * CONTENIDO DE MODO DESCANSO - VERTICAL (ANILLO PROMINENTE + CONTROLES -15s / +15s / SALTAR + SERIES)
 */
@Composable
private fun TvRestModeVerticalContent(
    restRemaining: Int,
    restTotal: Int,
    nextSet: Int,
    totalSets: Int,
    completedSetsCount: Int = 0,
    completedSetNumbers: List<Int> = emptyList(),
    onIncreaseRest: () -> Unit = {},
    onDecreaseRest: () -> Unit = {},
    onSkipRest: () -> Unit = {},
    onSelectSet: (Int) -> Unit = {}
) {
    val progress = if (restTotal > 0) {
        (restRemaining.toFloat() / restTotal).coerceIn(0f, 1f)
    } else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 350, easing = LinearEasing),
        label = "restProgressVert"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Anillo prominente de cuenta regresiva
            Box(
                modifier = Modifier.size(106.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 10.dp.toPx()
                    val radius = (size.minDimension - strokeWidth) / 2
                    val centerOffset = Offset(size.width / 2, size.height / 2)

                    drawCircle(
                        color = DarkSurfaceVariant,
                        radius = radius,
                        center = centerOffset,
                        style = Stroke(width = strokeWidth)
                    )

                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(AzulElectrico, CianTech, AzulElectrico)
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = Offset(centerOffset.x - radius, centerOffset.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatTvRestTime(restRemaining),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary
                    )
                    Text(
                        text = "DESCANSO",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech
                    )
                }
            }

            // Info de descanso y botones -15s / +15s / Saltar en vivo
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val allDone = completedSetsCount >= totalSets && totalSets > 0
                Text(
                    text = if (allDone) "Series completadas ($totalSets/$totalSets)" else "Siguiente: Serie $nextSet de $totalSets",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Remove,
                        label = "-15s",
                        compact = true,
                        onClick = onDecreaseRest,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Add,
                        label = "+15s",
                        compact = true,
                        contentColor = CianTech,
                        onClick = onIncreaseRest,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        label = "Saltar",
                        isPrimary = true,
                        compact = true,
                        onClick = onSkipRest,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        TvSetsTracker(
            totalSets = totalSets,
            currentSet = nextSet,
            completedSetsCount = completedSetsCount,
            completedSetNumbers = completedSetNumbers,
            weightKg = 0.0,
            reps = 0,
            isResting = true,
            isCompact = true,
            onSelectSet = onSelectSet
        )
    }
}

/**
 * Barra Interactiva de Control Remoto de TV
 */
@Composable
private fun TvRemoteControlBar(
    isPaused: Boolean,
    isResting: Boolean,
    isSoundEnabled: Boolean,
    orientationLabel: String,
    isStandalone: Boolean = false,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester = remember { FocusRequester() },
    primaryActionFocusRequester: FocusRequester = remember { FocusRequester() },
    onToggleSound: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit = {},
    onDiscardWorkout: () -> Unit = {},
    onLogSet: () -> Unit = {},
    onAddSet: () -> Unit = {},
    onOpenMusicControl: () -> Unit = {},
    isCompact: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DarkSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (isCompact) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Fila 1 (Acciones de Entrenamiento): 4 botones equilibrados en ancho vertical
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = if (isResting) Icons.AutoMirrored.Filled.ArrowForward else Icons.Default.Check,
                        label = if (isResting) "Saltar" else "Registrar",
                        onClick = { if (isResting) onSkipRest() else onLogSet() },
                        isPrimary = true,
                        compact = true,
                        modifier = Modifier
                            .weight(1.3f)
                            .focusRequester(primaryActionFocusRequester)
                    )

                    TvRemoteActionButton(
                        icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        label = if (isPaused) "Reanudar" else "Pausar",
                        onClick = onTogglePause,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.Add,
                        label = "Serie",
                        onClick = onAddSet,
                        compact = true,
                        modifier = Modifier.weight(0.9f)
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.Flag,
                        label = "Terminar",
                        contentColor = SuccessGreen,
                        onClick = onFinishWorkout,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Fila 2 (Navegación y Utilidades): 5 botones compactos bien distribuidos
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipPrevious,
                        label = "Ant.",
                        onClick = onPrevExercise,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipNext,
                        label = "Sig.",
                        onClick = onNextExercise,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.ScreenRotation,
                        label = "Girar",
                        onClick = onRotateScreen,
                        compact = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(rotateFocusRequester)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.MusicNote,
                        label = "Música",
                        contentColor = CianTech,
                        onClick = onOpenMusicControl,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Mute",
                        onClick = onToggleSound,
                        compact = true,
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        onClick = onDisconnect,
                        compact = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Grupo 1: Acciones de serie y control de reproducción
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = if (isResting) Icons.AutoMirrored.Filled.ArrowForward else Icons.Default.Check,
                        label = if (isResting) "Saltar" else "Registrar Serie",
                        onClick = { if (isResting) onSkipRest() else onLogSet() },
                        isPrimary = true,
                        modifier = Modifier.focusRequester(primaryActionFocusRequester)
                    )

                    TvRemoteActionButton(
                        icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        label = if (isPaused) "Reanudar" else "Pausar",
                        onClick = onTogglePause
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.Add,
                        label = "Serie",
                        onClick = onAddSet
                    )

                    // Separador visual sutil
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .width(1.dp)
                            .height(22.dp)
                            .background(DarkBorder)
                    )

                    // Grupo 2: Navegación entre ejercicios
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipPrevious,
                        label = "Anterior",
                        onClick = onPrevExercise
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.SkipNext,
                        label = "Siguiente",
                        onClick = onNextExercise
                    )
                }

                // Grupo 3: Finalización y utilidades de pantalla
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Flag,
                        label = "Terminar",
                        contentColor = SuccessGreen,
                        onClick = onFinishWorkout
                    )

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .width(1.dp)
                            .height(22.dp)
                            .background(DarkBorder)
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.ScreenRotation,
                        label = "Girar",
                        onClick = onRotateScreen,
                        modifier = Modifier.focusRequester(rotateFocusRequester)
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.MusicNote,
                        label = "Música",
                        contentColor = CianTech,
                        onClick = onOpenMusicControl
                    )

                    TvRemoteActionButton(
                        icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        label = if (isSoundEnabled) "Audio" else "Silencio",
                        onClick = onToggleSound
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        onClick = onDisconnect
                    )
                }
            }
        }
    }
}

@Composable
fun TvRemoteActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shortcutKey: String = "",
    isPrimary: Boolean = false,
    contentColor: Color? = null,
    compact: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1.0f,
        animationSpec = tween(120),
        label = "btn_scale"
    )

    val containerColor = when {
        isFocused -> AzulElectrico
        isPrimary -> if (TvThemeManager.isDarkTheme) Color(0xFF0E2947) else AzulElectrico.copy(alpha = 0.14f)
        else -> DarkSurfaceVariant
    }

    val borderColor = when {
        isFocused -> Color.White
        isPrimary -> AzulElectrico.copy(alpha = 0.85f)
        else -> DarkBorder
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = if (compact) 32.dp else 36.dp)
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = borderColor
        )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 11.dp,
                vertical = if (compact) 6.dp else 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isFocused) Color.White else (contentColor ?: if (isPrimary) CianTech else TextPrimary),
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
            if (label.isNotBlank()) {
                Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) Color.White else (contentColor ?: TextPrimary),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (shortcutKey.isNotBlank()) {
                Spacer(modifier = Modifier.width(5.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (isFocused) Color(0x33000000) else DarkSurface
                ) {
                    Text(
                        text = shortcutKey,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isFocused) Color.White else TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun TvExerciseGuideDialog(
    exerciseName: String,
    instructions: String?,
    safetyRecommendations: String?,
    allowInstructions: Boolean,
    allowSafety: Boolean,
    planName: String,
    isVertical: Boolean,
    onDismiss: () -> Unit
) {
    val closeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try { closeFocusRequester.requestFocus() } catch (_: Exception) {}
    }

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

    val effectiveVertical = LocalTvOrientation.current.isVerticalLayout || isVertical
    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth(if (effectiveVertical) 0.94f else 0.84f)
                .fillMaxHeight(if (effectiveVertical) 0.84f else 0.82f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "INSTRUCCIONES Y RECOMENDACIONES",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = exerciseName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cerrar",
                        isPrimary = true,
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(closeFocusRequester)
                    )
                }

                if (effectiveVertical) {
                    val vScrollState = rememberScrollState()
                    val vScope = rememberCoroutineScope()
                    DisposableEffect(vScrollState) {
                        val rawHandler: (Int) -> Boolean = { deltaPx ->
                            if (vScrollState.maxValue <= 0) {
                                false
                            } else {
                                val target = (vScrollState.value + deltaPx).coerceIn(0, vScrollState.maxValue)
                                vScope.launch { vScrollState.animateScrollTo(target) }
                                true
                            }
                        }
                        com.kynectia.tv.system.TvExerciseScrollController.register(rawHandler)
                        onDispose {
                            com.kynectia.tv.system.TvExerciseScrollController.unregister(rawHandler)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(vScrollState),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TvGuideInstructionsPanel(parsedSteps, allowInstructions, planName, Modifier.fillMaxWidth(), scrollable = false)
                        TvGuideSafetyPanel(parsedSafetyTips, allowSafety, planName, Modifier.fillMaxWidth(), scrollable = false)
                    }
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        TvGuideInstructionsPanel(
                            parsedSteps,
                            allowInstructions,
                            planName,
                            Modifier
                                .weight(1.25f)
                                .fillMaxHeight()
                        )
                        TvGuideSafetyPanel(
                            parsedSafetyTips,
                            allowSafety,
                            planName,
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvGuideInstructionsPanel(
    steps: List<String>,
    allowed: Boolean,
    planName: String,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true
) {
    val panelScroll = rememberScrollState()
    val panelScope = rememberCoroutineScope()
    var panelFocused by remember { mutableStateOf(false) }

    DisposableEffect(scrollable, panelFocused, panelScroll) {
        val rawHandler: (Int) -> Boolean = { deltaPx ->
            if (!scrollable || !panelFocused || panelScroll.maxValue <= 0) {
                false
            } else {
                val target = (panelScroll.value + deltaPx).coerceIn(0, panelScroll.maxValue)
                panelScope.launch { panelScroll.animateScrollTo(target) }
                true
            }
        }
        if (scrollable && panelFocused) {
            com.kynectia.tv.system.TvExerciseScrollController.register(rawHandler)
        }
        onDispose {
            com.kynectia.tv.system.TvExerciseScrollController.unregister(rawHandler)
        }
    }

    Surface(
        modifier = modifier.then(
            if (scrollable) {
                Modifier
                    .onPreviewKeyEvent { keyEvent ->
                        val native = keyEvent.nativeKeyEvent
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) {
                            when (native.keyCode) {
                                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (panelScroll.value < panelScroll.maxValue) {
                                        panelScope.launch { panelScroll.animateScrollTo((panelScroll.value + 160).coerceAtMost(panelScroll.maxValue)) }
                                        true
                                    } else false
                                }
                                android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (panelScroll.value > 0) {
                                        panelScope.launch { panelScroll.animateScrollTo((panelScroll.value - 160).coerceAtLeast(0)) }
                                        true
                                    } else false
                                }
                                else -> false
                            }
                        } else false
                    }
                    .onFocusChanged { panelFocused = it.isFocused }
                    .focusable()
            } else Modifier
        ),
        shape = RoundedCornerShape(14.dp),
        color = DarkBackground,
        border = BorderStroke(if (panelFocused) 2.dp else 1.dp, if (panelFocused) CianTech else DarkBorder)
    ) {
        Column(
            modifier = (if (scrollable) Modifier.fillMaxSize().verticalScroll(panelScroll) else Modifier.fillMaxWidth())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Default.FormatListNumbered, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                Text(
                    text = if (scrollable && panelScroll.maxValue > 0) "PASO A PASO • ↑/↓" else "PASO A PASO",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    letterSpacing = 0.8.sp
                )
            }
            if (!allowed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Las instrucciones paso a paso no están habilitadas en $planName.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else if (steps.isNotEmpty()) {
                steps.forEachIndexed { idx, step ->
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
            } else {
                Text(
                    text = "Ejecuta el movimiento con control técnico, manteniendo la columna neutra y el rango completo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun TvGuideSafetyPanel(
    tips: List<String>,
    allowed: Boolean,
    planName: String,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (allowed) Color(0x1CF59E0B) else DarkBackground,
        border = BorderStroke(1.dp, if (allowed) KynectiaOrange.copy(alpha = 0.55f) else DarkBorder)
    ) {
        Column(
            modifier = (if (scrollable) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(18.dp))
                Text(
                    text = "SEGURIDAD Y TIPS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = KynectiaOrange,
                    letterSpacing = 0.8.sp
                )
            }
            if (!allowed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = KynectiaOrange, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Las recomendaciones de seguridad están disponibles en planes superiores ($planName).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else if (tips.isNotEmpty()) {
                tips.forEach { tip ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = KynectiaOrange,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp)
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
                    text = "Controla la bajada, activa el core y evita cargas que comprometan tu postura.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
internal fun TvExerciseEnglishSubtitle(
    exerciseName: String,
    exerciseNameEn: String?,
    modifier: Modifier = Modifier,
    glassStyle: Boolean = true,
    compact: Boolean = false
) {
    val resolvedNameEn = remember(exerciseName, exerciseNameEn) {
        if (!exerciseNameEn.isNullOrBlank()) {
            exerciseNameEn.trim()
        } else {
            TvOfflineCacheStorage.getCachedExercises()
                ?.find { it.name.equals(exerciseName, ignoreCase = true) }
                ?.name_en
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }
    }
    if (!resolvedNameEn.isNullOrBlank() && !resolvedNameEn.equals(exerciseName.trim(), ignoreCase = true)) {
        Text(
            text = resolvedNameEn,
            fontSize = if (compact) 11.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            color = if (glassStyle) CristalCyan.copy(alpha = 0.85f) else CianTech.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    }
}

@Composable
internal fun TvEquipmentBadge(
    exerciseName: String,
    equipmentNames: List<String>,
    modifier: Modifier = Modifier,
    glassStyle: Boolean = true,
    compact: Boolean = false,
    firstFocusRequester: FocusRequester? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onFocusStateChange: ((Boolean) -> Unit)? = null
) {
    val resolvedNames = remember(exerciseName, equipmentNames) {
        if (equipmentNames.isNotEmpty()) {
            equipmentNames.filter { it.isNotBlank() }
        } else {
            TvOfflineCacheStorage.getCachedExercises()
                ?.find { it.name.equals(exerciseName, ignoreCase = true) }
                ?.resolvedEquipmentNames()
                ?.filter { it.isNotBlank() }
                .orEmpty()
        }
    }
    val hasEquipment = resolvedNames.isNotEmpty()
    val accent = if (glassStyle) CristalCyan else CianTech

    if (!hasEquipment) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (glassStyle) Color(0x2816D6DF) else accent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, accent.copy(alpha = if (glassStyle) 0.55f else 0.45f)),
            modifier = modifier
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 7.dp else 9.dp,
                    vertical = if (compact) 2.5.dp else 3.5.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccessibilityNew,
                    contentDescription = "Peso corporal",
                    tint = accent,
                    modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                )
                Text(
                    text = "Peso corporal",
                    fontSize = if (compact) 9.5.sp else 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (glassStyle) CristalTextPrimary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        val requesters = remember(resolvedNames) { resolvedNames.map { FocusRequester() } }
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            resolvedNames.forEachIndexed { idx, eqName ->
                var eqFocused by remember(eqName) { mutableStateOf(false) }
                val req = if (idx == 0 && firstFocusRequester != null) firstFocusRequester else requesters[idx]
                Surface(
                    onClick = { com.kynectia.tv.ui.common.TvCatalogInfoController.openEquipment(eqName) },
                    shape = RoundedCornerShape(999.dp),
                    color = when {
                        eqFocused -> Color(0xFF0F172A)
                        glassStyle -> Color(0x2816D6DF)
                        else -> accent.copy(alpha = 0.14f)
                    },
                    border = BorderStroke(
                        if (eqFocused) 2.5.dp else 1.dp,
                        if (eqFocused) Color.White else accent.copy(alpha = if (glassStyle) 0.65f else 0.55f)
                    ),
                    modifier = Modifier
                        .focusRequester(req)
                        .onFocusChanged {
                            eqFocused = it.isFocused
                            onFocusStateChange?.invoke(it.isFocused)
                        }
                        .tvDirKeyJump(
                            onUp = onUp,
                            onDown = onDown,
                            onLeft = if (idx > 0) {
                                { requesters[idx - 1].safeRequestFocus() }
                            } else null,
                            onRight = if (idx < resolvedNames.lastIndex) {
                                { requesters[idx + 1].safeRequestFocus() }
                            } else null
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (compact) 7.dp else 9.dp,
                            vertical = if (compact) 2.5.dp else 3.5.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FitnessCenter,
                            contentDescription = eqName,
                            tint = if (eqFocused) Color.White else accent,
                            modifier = Modifier.size(if (compact) 11.dp else 13.dp)
                        )
                        Text(
                            text = eqName,
                            fontSize = if (compact) 9.5.sp else 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                eqFocused -> Color.White
                                glassStyle -> CristalTextPrimary
                                else -> TextPrimary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFinishWorkoutDialog(
    routineName: String,
    onSaveAndFinish: () -> Unit,
    onDiscardWithoutSaving: () -> Unit,
    onDismiss: () -> Unit
) {
    val saveFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(90)
        try { saveFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.6f)),
            modifier = Modifier.widthIn(min = 340.dp, max = 500.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = null,
                    tint = SuccessGreen,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "¿TERMINAR ENTRENAMIENTO?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Elige si deseas guardar el progreso de \"$routineName\" en tu historial o terminar sin guardar el registro.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                TvRemoteActionButton(
                    icon = Icons.Default.CheckCircle,
                    label = "Guardar y Finalizar",
                    isPrimary = true,
                    contentColor = SuccessGreen,
                    onClick = onSaveAndFinish,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(saveFocusRequester)
                )
                TvRemoteActionButton(
                    icon = Icons.Default.DeleteOutline,
                    label = "Terminar sin guardar",
                    contentColor = ErrorRed,
                    onClick = onDiscardWithoutSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                TvRemoteActionButton(
                    icon = Icons.Default.Close,
                    label = "Seguir entrenando",
                    contentColor = TextSecondary,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
