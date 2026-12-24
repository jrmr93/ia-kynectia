package com.kynectia.app.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.RoutineExerciseDetail
import com.kynectia.app.data.model.WorkoutRoutine
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.UniversalMusicBar
import com.kynectia.app.utils.VideoThumbnailManager
import java.util.Locale

/**
 * Interfaz del Tema Visual "Cristal" para Android Mobile:
 * - Video demostrativo del ejercicio reproduciéndose a pantalla completa de fondo.
 * - Paneles flotantes translúcidos tipo vidrio esmerilado con bordes finos y acentos esmeralda/cian.
 * - Mantiene absolutamente todas las funcionalidades de entrenamiento, TV Cast, música universal,
 *   edición/repetición de series, notas, AI Coach, estadísticas, sustitución e instrucciones.
 */
@Composable
fun MobileCristalWorkoutContent(
    routine: WorkoutRoutine,
    currentExercise: RoutineExerciseDetail,
    currentSets: List<ExerciseSetState>,
    state: PlayerUiState,
    athleteName: String,
    calculatedOneRm: Int,
    isTvConnected: Boolean,
    allSetsCompleted: Boolean,
    isSelectedCompleted: Boolean,
    swipeModifier: Modifier,
    viewModel: WorkoutPlayerViewModel,
    onExitClick: () -> Unit,
    onShowTvCast: () -> Unit,
    onShowStats: () -> Unit,
    onShowSwap: () -> Unit,
    onShowFinish: () -> Unit,
    onShowGuide: () -> Unit,
    onShowRestPicker: () -> Unit,
    onShowInterval: () -> Unit,
    onShowNotes: () -> Unit,
    onShowAiCoach: () -> Unit,
    onEditSet: (Int) -> Unit
) {
    val context = LocalContext.current
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val allowVideo = subscription.features.allowVideoPlayback
    val resolvedVideoUrl = ApiClient.resolveMediaUrl(context, currentExercise.demo_video_url)
    val capturedThumb = VideoThumbnailManager.capturedThumbnails[currentExercise.exercise_id]
    val resolvedImageUrl = VideoThumbnailManager.resolveEffectiveImageUrl(
        context = context,
        exerciseId = currentExercise.exercise_id,
        demoImageUrl = currentExercise.demo_image_url ?: capturedThumb
    )

    var showMoreMenu by remember { mutableStateOf(false) }
    var panelsHidden by remember { mutableStateOf(false) }

    val progressFraction = if (routine.exercises.isNotEmpty()) {
        ((state.currentExerciseIndex + 1).toFloat() / routine.exercises.size.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val progressPercent = (progressFraction * 100f).toInt()

    val activeSet = currentSets.getOrNull(state.selectedSetIndex)
    val activeWeight = activeSet?.weightKg ?: state.weightKgInput
    val activeReps = activeSet?.reps ?: state.completedRepsInput
    val activeRestSeconds = if (state.isResting) {
        state.restSecondsRemaining
    } else {
        activeSet?.restSeconds ?: state.restSecondsTotal
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CristalBgDeep)
            .then(swipeModifier)
    ) {
        // ============================================================
        // CAPA 0: VIDEO DEL EJERCICIO A PANTALLA COMPLETA DE FONDO
        // ============================================================
        if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
            if (!resolvedImageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = resolvedImageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.2f,
                    modifier = Modifier.fillMaxSize()
                )
            }
            ExerciseVideoPlayer(
                videoUrl = resolvedVideoUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp
            )
        } else if (!resolvedImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = resolvedImageUrl,
                contentDescription = currentExercise.exercise_name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(listOf(Color(0xFF162736), CristalBgDeep))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = CristalCyan.copy(alpha = 0.25f),
                    modifier = Modifier.size(92.dp)
                )
            }
        }

        // Gradientes sutiles superior e inferior para legibilidad sobre el video
        if (!panelsHidden) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xBF070C12), Color(0x4D070C12), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x73070C12), Color(0xD9060B10))
                        )
                    )
            )

            // Capa táctil central sobre el video para abrir instrucciones y tips
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onShowGuide() }
            )
        }

        // ============================================================
        // CAPA 1: PANELES CRISTAL FLOTANTES (SUPERIOR + CENTRO + CONSOLA)
        // ============================================================
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. ZONA SUPERIOR: Barra flotante de cristal + Tarjeta flotante del ejercicio
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileCristalGlassCard(
                    cornerRadius = 18.dp,
                    backgroundColor = CristalGlassSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Volver + Cronómetro/Pausa
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MobileCristalIconPill(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver",
                                onClick = onExitClick
                            )

                            val elapsedMins = state.elapsedWorkoutSeconds / 60
                            val elapsedSecs = state.elapsedWorkoutSeconds % 60
                            val formattedElapsed = String.format(Locale.US, "%02d:%02d", elapsedMins, elapsedSecs)

                            Surface(
                                onClick = { viewModel.togglePause() },
                                shape = RoundedCornerShape(999.dp),
                                color = if (state.isPaused) Color(0x33F59E0B) else Color(0x2E00F28B),
                                border = BorderStroke(
                                    1.dp,
                                    if (state.isPaused) WarningAmber.copy(alpha = 0.7f)
                                    else if (isTvConnected) CristalCyan.copy(alpha = 0.7f)
                                    else CristalEmerald.copy(alpha = 0.6f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                        contentDescription = "Pausar",
                                        tint = if (state.isPaused) WarningAmber else CristalEmerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = formattedElapsed,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = CristalTextPrimary
                                    )
                                    if (isTvConnected) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(CristalCyan)
                                        )
                                    }
                                }
                            }
                        }

                        // Botones de acción derecha: Ocultar/Mostrar paneles, Girar TV, Stats, Swap, Terminar, Más
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            MobileCristalIconPill(
                                icon = if (panelsHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (panelsHidden) "Mostrar paneles" else "Ocultar paneles",
                                tint = if (panelsHidden) CristalCyan else CristalTextPrimary,
                                onClick = { panelsHidden = !panelsHidden }
                            )
                            if (!panelsHidden) {
                                if (isTvConnected) {
                                    MobileCristalIconPill(
                                        icon = Icons.Default.ScreenRotation,
                                        contentDescription = "Girar TV",
                                        tint = CristalCyan,
                                        onClick = { TvCastManager.rotateTvScreen(context) }
                                    )
                                }
                                MobileCristalIconPill(
                                    icon = Icons.Default.Leaderboard,
                                    contentDescription = "Estadísticas",
                                    onClick = onShowStats
                                )
                                MobileCristalIconPill(
                                    icon = Icons.Default.Autorenew,
                                    contentDescription = "Sustituir",
                                    onClick = onShowSwap
                                )
                                MobileCristalIconPill(
                                    icon = Icons.Default.Flag,
                                    contentDescription = "Terminar",
                                    tint = CristalEmerald,
                                    onClick = onShowFinish
                                )
                                Box {
                                    MobileCristalIconPill(
                                        icon = Icons.Default.MoreHoriz,
                                        contentDescription = "Más opciones",
                                        onClick = { showMoreMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false },
                                        modifier = Modifier.background(Color(0xFF141E28))
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("📺 Transmitir a TV", color = CristalTextPrimary) },
                                            onClick = {
                                                showMoreMenu = false
                                                onShowTvCast()
                                            }
                                        )
                                        if (isTvConnected) {
                                            DropdownMenuItem(
                                                text = { Text("🔄 Girar Pantalla TV", color = CristalTextPrimary) },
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
                                                    color = CristalTextPrimary
                                                )
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.togglePause()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("🏁 Finalizar Entrenamiento", color = CristalEmerald) },
                                            onClick = {
                                                showMoreMenu = false
                                                onShowFinish()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Tarjeta flotante del ejercicio actual (con segmentos y botón de instrucciones/tips)
                if (!panelsHidden) {
                MobileCristalGlassCard(
                    cornerRadius = 16.dp,
                    backgroundColor = CristalGlassSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onShowGuide() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${routine.exercises.size} • ${routine.name.uppercase()}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = CristalCyan,
                                letterSpacing = 0.6.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (state.currentExerciseIndex > 0) {
                                    Icon(
                                        imageVector = Icons.Default.ChevronLeft,
                                        contentDescription = "Anterior",
                                        tint = CristalTextPrimary,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { viewModel.previousExercise() }
                                    )
                                }
                                if (state.currentExerciseIndex < routine.exercises.size - 1) {
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "Siguiente",
                                        tint = CristalTextPrimary,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { viewModel.nextExercise() }
                                    )
                                }
                            }
                        }

                        Text(
                            text = currentExercise.exercise_name ?: "Ejercicio #${currentExercise.sequence_order}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            color = CristalTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 20.sp
                        )

                        MobileExerciseEnglishSubtitle(
                            exerciseName = currentExercise.exercise_name ?: "",
                            exerciseNameEn = resolveMobileExerciseNameEn(currentExercise, state.availableExercisesCatalog),
                            glassStyle = true
                        )

                        MobileEquipmentBadge(
                            equipmentNames = resolveMobileEquipmentNames(currentExercise, state.availableExercisesCatalog),
                            glassStyle = true
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append("SERIES: ${currentSets.size}")
                                    if (calculatedOneRm > 0) append("  •  1RM: $calculatedOneRm kg")
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CristalTextSecondary
                            )

                            Surface(
                                onClick = onShowGuide,
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0x3316D6DF),
                                border = BorderStroke(1.dp, CristalCyan.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = CristalCyan,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Instrucciones y tips",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CristalTextPrimary
                                    )
                                }
                            }
                        }

                        // Segmentos interactivos de ejercicios
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            routine.exercises.forEachIndexed { idx, _ ->
                                val isActive = idx == state.currentExerciseIndex
                                val isDone = idx < state.currentExerciseIndex
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            when {
                                                isActive -> CristalEmerald
                                                isDone -> CristalCyan.copy(alpha = 0.75f)
                                                else -> Color(0x38FFFFFF)
                                            }
                                        )
                                        .clickable { viewModel.jumpToExercise(idx) }
                                )
                            }
                        }
                    }
                }
            }
            } // fin if (!panelsHidden) tarjeta ejercicio

            // 2. VENTANA CENTRAL ABIERTA DEL VIDEO (o ANILLO DE DESCANSO FLOTANTE)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (state.isResting && !panelsHidden) {
                    MobileCristalFloatingRestRing(
                        secondsRemaining = state.restSecondsRemaining,
                        secondsTotal = state.restSecondsTotal,
                        nextSetNumber = state.currentSetNumber,
                        totalSets = currentSets.size,
                        onAdjustSeconds = { viewModel.addRestTime(it) },
                        onSkipRest = { viewModel.skipRest() }
                    )
                }
            }

            // 3. CONSOLA INFERIOR UNIFICADA DE CRISTAL
            if (!panelsHidden) {
            MobileCristalGlassCard(
                cornerRadius = 22.dp,
                backgroundColor = CristalGlassSurfaceStrong,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Fila 1: Progreso + accesos rápidos Descanso e Intervalo
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(0.42f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Progreso: $progressPercent%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CristalTextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x33FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFraction.coerceAtLeast(0.05f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.horizontalGradient(listOf(CristalCyan, CristalEmerald)))
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = onShowRestPicker,
                                shape = RoundedCornerShape(999.dp),
                                color = CristalGlassPill,
                                border = BorderStroke(1.dp, if (state.isResting) CristalCyan else CristalGlassBorderSoft)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null, tint = CristalCyan, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = formatMobileCristalRest(activeRestSeconds),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CristalTextPrimary
                                    )
                                }
                            }
                            Surface(
                                onClick = onShowInterval,
                                shape = RoundedCornerShape(999.dp),
                                color = CristalGlassPill,
                                border = BorderStroke(1.dp, CristalGlassBorderSoft)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Timer, contentDescription = null, tint = CristalTextSecondary, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = "Cadencia",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CristalTextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Fila 2: SERIE ACTUAL + Nodos circulares + Botones +/- serie
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "SERIE ${state.currentSetNumber}/${currentSets.size.coerceAtLeast(1)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = CristalTextPrimary
                            )
                            MobileCristalSetNodes(
                                sets = currentSets,
                                selectedIndex = state.selectedSetIndex
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Surface(
                                onClick = { viewModel.addSet() },
                                shape = RoundedCornerShape(8.dp),
                                color = CristalGlassPill,
                                border = BorderStroke(1.dp, CristalGlassBorderSoft)
                            ) {
                                Text(
                                    text = "+ Serie",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CristalCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (currentSets.size > 1) {
                                Surface(
                                    onClick = { viewModel.deleteLastSet() },
                                    shape = RoundedCornerShape(8.dp),
                                    color = CristalGlassPill,
                                    border = BorderStroke(1.dp, CristalGlassBorderSoft)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Quitar última serie",
                                        tint = CristalTextSecondary,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                            .size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Fila 3: Píldoras de series seleccionables / repetibles + editar
                    val listState = rememberLazyListState()
                    LaunchedEffect(state.selectedSetIndex) {
                        try { listState.animateScrollToItem(state.selectedSetIndex.coerceAtLeast(0)) } catch (_: Exception) {}
                    }
                    LazyRow(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(currentSets) { idx, setItem ->
                            val isSelected = idx == state.selectedSetIndex
                            val wTxt = if (setItem.weightKg % 1.0 == 0.0) "${setItem.weightKg.toInt()}kg"
                                       else String.format(Locale.US, "%.1fkg", setItem.weightKg)
                            Surface(
                                onClick = {
                                    if (setItem.isCompleted && isSelected) {
                                        viewModel.selectSet(idx, reopenIfCompleted = true)
                                    } else {
                                        viewModel.selectSet(idx)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) Color.Transparent else CristalGlassPill,
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        isSelected -> CristalEmerald
                                        setItem.isCompleted -> CristalEmerald.copy(alpha = 0.45f)
                                        else -> CristalGlassBorderSoft
                                    }
                                ),
                                modifier = Modifier.height(29.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (isSelected) {
                                                Modifier.background(
                                                    Brush.horizontalGradient(listOf(CristalCyan, CristalEmerald))
                                                )
                                            } else Modifier
                                        )
                                        .padding(horizontal = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (isSelected) {
                                            Text(
                                                text = "S${setItem.setNumber} • ${if (setItem.isCompleted) "HECHA" else "ACTIVA"} • $wTxt • ${setItem.reps}r",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black,
                                                color = CristalOnEmerald,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Editar serie",
                                                tint = CristalOnEmerald,
                                                modifier = Modifier
                                                    .size(13.dp)
                                                    .clickable { onEditSet(idx) }
                                            )
                                        } else {
                                            Text(
                                                text = "S${setItem.setNumber}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = CristalTextPrimary
                                            )
                                            if (setItem.isCompleted) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = CristalEmerald,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Fila 4: 3 Tarjetas Stepper de Cristal (REPS | CARGA | DESCANSO)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        MobileCristalStepperCard(
                            label = "REPS",
                            valueText = "$activeReps",
                            subtitle = "±1 rep",
                            onDecrease = { viewModel.updateRepsInput(-1) },
                            onIncrease = { viewModel.updateRepsInput(1) },
                            onValueClick = { onEditSet(state.selectedSetIndex) },
                            modifier = Modifier.weight(1f)
                        )
                        MobileCristalStepperCard(
                            label = "CARGA (KG)",
                            valueText = String.format(Locale.US, "%.1f", activeWeight),
                            subtitle = "±2.5 kg",
                            onDecrease = { viewModel.updateWeightInput(-2.5) },
                            onIncrease = { viewModel.updateWeightInput(2.5) },
                            onValueClick = { onEditSet(state.selectedSetIndex) },
                            modifier = Modifier.weight(1.1f)
                        )
                        MobileCristalStepperCard(
                            label = "DESCANSO",
                            valueText = formatMobileCristalRest(activeRestSeconds),
                            subtitle = "±15 s",
                            highlight = state.isResting,
                            onDecrease = {
                                if (state.isResting) viewModel.addRestTime(-15)
                                else viewModel.updateSetRestSeconds(state.selectedSetIndex, (activeRestSeconds - 15).coerceAtLeast(5))
                            },
                            onIncrease = {
                                if (state.isResting) viewModel.addRestTime(15)
                                else viewModel.updateSetRestSeconds(state.selectedSetIndex, (activeRestSeconds + 15).coerceAtMost(600))
                            },
                            onValueClick = onShowRestPicker,
                            modifier = Modifier.weight(1.1f)
                        )
                    }

                    // Fila 5: Barra Universal de Música en estilo Cristal (API Spotify / Parlante / BT / Apps / PiP)
                    UniversalMusicBar(glassStyle = true)

                    // Fila 6: Nota + AI Coach + Botón Esmeralda Principal Registrar/Repetir/Siguiente
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MobileCristalSquareActionButton(
                            icon = Icons.Default.EditNote,
                            label = "Nota",
                            onClick = onShowNotes
                        )
                        MobileCristalSquareActionButton(
                            icon = Icons.Default.AutoAwesome,
                            label = "Coach",
                            tint = CristalCyan,
                            onClick = onShowAiCoach
                        )

                        val ctaLabel = when {
                            isSelectedCompleted -> "REPETIR SERIE ${activeSet?.setNumber ?: state.currentSetNumber}"
                            allSetsCompleted && state.currentExerciseIndex == routine.exercises.size - 1 -> "FINALIZAR RUTINA"
                            allSetsCompleted -> "SIGUIENTE EJERCICIO"
                            else -> "REGISTRAR SERIE"
                        }
                        val ctaIcon = when {
                            isSelectedCompleted -> Icons.Default.Replay
                            allSetsCompleted && state.currentExerciseIndex == routine.exercises.size - 1 -> Icons.Default.Flag
                            allSetsCompleted -> Icons.Default.SkipNext
                            else -> Icons.Default.Check
                        }

                        Surface(
                            onClick = {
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
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, Color(0x8899FFD4)),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF00E488), CristalEmerald, Color(0xFF22FF9E))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = ctaIcon,
                                        contentDescription = null,
                                        tint = CristalOnEmerald,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = ctaLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.6.sp,
                                        color = CristalOnEmerald,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            } // fin if (!panelsHidden) consola inferior
        }
    }
}

@Composable
internal fun resolveMobileExerciseNameEn(
    exercise: RoutineExerciseDetail,
    catalog: List<com.kynectia.app.data.model.Exercise>
): String? {
    return remember(exercise.exercise_id, exercise.exercise_name, exercise.exercise_name_en, catalog) {
        exercise.exercise_name_en?.trim()?.takeIf { it.isNotBlank() }
            ?: catalog.find {
                it.id == exercise.exercise_id ||
                    it.name.equals(exercise.exercise_name ?: "", ignoreCase = true)
            }?.name_en?.trim()?.takeIf { it.isNotBlank() }
    }
}

@Composable
internal fun MobileExerciseEnglishSubtitle(
    exerciseName: String,
    exerciseNameEn: String?,
    modifier: Modifier = Modifier,
    glassStyle: Boolean = true
) {
    val clean = exerciseNameEn?.trim()
    if (!clean.isNullOrBlank() && !clean.equals(exerciseName.trim(), ignoreCase = true)) {
        Text(
            text = clean,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            color = if (glassStyle) CristalCyan.copy(alpha = 0.85f) else KynectiaBlueLight.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    }
}

@Composable
internal fun resolveMobileEquipmentNames(
    exercise: RoutineExerciseDetail,
    catalog: List<com.kynectia.app.data.model.Exercise>
): List<String> {
    return remember(exercise.exercise_id, exercise.exercise_name, exercise.equipment_names, catalog) {
        if (exercise.equipment_names.isNotEmpty()) {
            exercise.equipment_names.filter { it.isNotBlank() }
        } else {
            catalog.find {
                it.id == exercise.exercise_id ||
                    it.name.equals(exercise.exercise_name ?: "", ignoreCase = true)
            }?.resolvedEquipmentNames()
                ?.filter { it.isNotBlank() }
                .orEmpty()
        }
    }
}

@Composable
internal fun MobileEquipmentBadge(
    equipmentNames: List<String>,
    modifier: Modifier = Modifier,
    glassStyle: Boolean = true
) {
    val cleanNames = equipmentNames.filter { it.isNotBlank() }
    val hasEquipment = cleanNames.isNotEmpty()
    val accent = if (glassStyle) CristalCyan else CianTech

    if (!hasEquipment) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (glassStyle) Color(0x2816D6DF) else accent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, accent.copy(alpha = if (glassStyle) 0.55f else 0.45f)),
            modifier = modifier
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccessibilityNew,
                    contentDescription = "Peso corporal",
                    tint = accent,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "Peso corporal",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (glassStyle) CristalTextPrimary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        Row(
            modifier = modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            cleanNames.forEach { eqName ->
                Surface(
                    onClick = { com.kynectia.app.ui.common.CatalogInfoController.openEquipment(eqName) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (glassStyle) Color(0x2816D6DF) else accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = if (glassStyle) 0.65f else 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FitnessCenter,
                            contentDescription = eqName,
                            tint = accent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = eqName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (glassStyle) CristalTextPrimary else TextPrimary,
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
private fun MobileCristalGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    backgroundColor: Color = CristalGlassSurface,
    borderColor: Color = CristalGlassBorder,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        backgroundColor.copy(alpha = (backgroundColor.alpha + 0.06f).coerceAtMost(0.95f)),
                        backgroundColor
                    )
                )
            )
            .border(1.dp, borderColor, shape),
        content = content
    )
}

@Composable
private fun MobileCristalIconPill(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = CristalTextPrimary,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color(0x2EFFFFFF),
        border = BorderStroke(0.8.dp, CristalGlassBorderSoft),
        modifier = Modifier.size(32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun MobileCristalSquareActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = CristalTextPrimary,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = CristalGlassPill,
        border = BorderStroke(1.dp, CristalGlassBorderSoft),
        modifier = Modifier
            .width(50.dp)
            .height(46.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Text(text = label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = CristalTextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun MobileCristalSetNodes(
    sets: List<ExerciseSetState>,
    selectedIndex: Int
) {
    val displaySets = sets.take(6)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        displaySets.forEachIndexed { idx, set ->
            val isSelected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .size(19.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isSelected -> Color(0x3316D6DF)
                            set.isCompleted -> Color(0x3300F28B)
                            else -> Color(0x22FFFFFF)
                        }
                    )
                    .border(
                        width = if (isSelected) 1.6.dp else 0.9.dp,
                        color = when {
                            isSelected -> CristalCyan
                            set.isCompleted -> CristalEmerald
                            else -> Color(0x40FFFFFF)
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${set.setNumber}",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isSelected -> CristalCyan
                        set.isCompleted -> CristalEmerald
                        else -> CristalTextSecondary
                    }
                )
            }
            if (idx < displaySets.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(1.dp)
                        .background(if (set.isCompleted) CristalEmerald.copy(alpha = 0.6f) else Color(0x33FFFFFF))
                )
            }
        }
    }
}

@Composable
private fun MobileCristalStepperCard(
    label: String,
    valueText: String,
    subtitle: String,
    highlight: Boolean = false,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onValueClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    MobileCristalGlassCard(
        cornerRadius = 14.dp,
        backgroundColor = CristalGlassTile,
        borderColor = if (highlight) CristalCyan.copy(alpha = 0.7f) else CristalGlassBorderSoft,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = if (highlight) CristalCyan else CristalTextSecondary,
                maxLines = 1
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onDecrease,
                    shape = CircleShape,
                    color = Color(0x38FFFFFF),
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("−", fontSize = 15.sp, fontWeight = FontWeight.Black, color = CristalTextPrimary)
                    }
                }
                Text(
                    text = valueText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = if (highlight) CristalCyan else CristalTextPrimary,
                    maxLines = 1,
                    modifier = Modifier.clickable { onValueClick() }
                )
                Surface(
                    onClick = onIncrease,
                    shape = CircleShape,
                    color = Color(0x38FFFFFF),
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("+", fontSize = 15.sp, fontWeight = FontWeight.Black, color = CristalTextPrimary)
                    }
                }
            }
            Text(
                text = subtitle,
                fontSize = 8.5.sp,
                color = CristalTextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MobileCristalFloatingRestRing(
    secondsRemaining: Int,
    secondsTotal: Int,
    nextSetNumber: Int,
    totalSets: Int,
    onAdjustSeconds: (Int) -> Unit,
    onSkipRest: () -> Unit
) {
    val safeTotal = secondsTotal.coerceAtLeast(1)
    val fraction = (secondsRemaining.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)

    MobileCristalGlassCard(
        cornerRadius = 24.dp,
        backgroundColor = Color(0xCC0D1821),
        borderColor = CristalCyan.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "DESCANSO • SIGUIENTE SERIE $nextSetNumber/$totalSets",
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp,
                color = CristalCyan
            )

            Box(
                modifier = Modifier
                    .requiredSize(124.dp)
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 8.dp.toPx()
                    val diameter = (minOf(size.width, size.height) - stroke).coerceAtLeast(1f)
                    val topLeft = Offset(
                        (size.width - diameter) / 2f,
                        (size.height - diameter) / 2f
                    )
                    val arcSize = Size(diameter, diameter)
                    drawArc(
                        color = Color(0x2EFFFFFF),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(listOf(CristalCyan, CristalEmerald, CristalCyan)),
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatMobileCristalRest(secondsRemaining),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Black,
                        color = CristalTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "de ${formatMobileCristalRest(safeTotal)}",
                        fontSize = 10.sp,
                        color = CristalTextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = { onAdjustSeconds(-15) },
                    shape = RoundedCornerShape(10.dp),
                    color = CristalGlassPill,
                    border = BorderStroke(1.dp, CristalGlassBorderSoft)
                ) {
                    Text("-15s", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CristalTextPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
                Surface(
                    onClick = { onAdjustSeconds(15) },
                    shape = RoundedCornerShape(10.dp),
                    color = CristalGlassPill,
                    border = BorderStroke(1.dp, CristalGlassBorderSoft)
                ) {
                    Text("+15s", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CristalTextPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
                Surface(
                    onClick = onSkipRest,
                    shape = RoundedCornerShape(10.dp),
                    color = CristalEmerald
                ) {
                    Text("Saltar", fontSize = 11.sp, fontWeight = FontWeight.Black, color = CristalOnEmerald, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
        }
    }
}

private fun formatMobileCristalRest(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}
