package com.kynectia.tv.ui.catalog

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.ui.AspectRatioFrameLayout
import coil.compose.AsyncImage
import com.kynectia.tv.data.Exercise
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvOfflineCacheStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvExerciseVideoPlayer
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.workout.TvEquipmentBadge
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import com.kynectia.tv.utils.TvVideoThumbnailManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sección "Ejercicios" para Android TV:
 * Permite explorar todo el catálogo de ejercicios directamente desde la TV con D-Pad,
 * filtrar por grupo muscular, visualizar el video en formato vertical 9:16 completo,
 * ver el nombre en inglés (name_en), implementos, instrucciones y recomendaciones de seguridad.
 */
@Composable
fun TvExercisesCatalogDialog(
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val orientation = LocalTvOrientation.current
    val isVertical = orientation.isVerticalLayout
    val scope = rememberCoroutineScope()
    val repository = remember { TvTrainingRepository(context.applicationContext) }
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()

    var exercises by remember {
        mutableStateOf(TvOfflineCacheStorage.getCachedExercises().orEmpty())
    }
    var isLoading by remember { mutableStateOf(exercises.isEmpty()) }
    var selectedMuscle by remember { mutableStateOf<String?>(null) }
    var selectedExercise by remember { mutableStateOf<Exercise?>(null) }
    // En modo vertical, al pulsar OK en un ejercicio se abre su ficha completa con video 9:16
    var openedVerticalDetail by remember { mutableStateOf<Exercise?>(null) }

    val backFocusRequester = remember { FocusRequester() }
    val firstItemFocusRequester = remember { FocusRequester() }

    val loadExercises: (Boolean) -> Unit = { showSpinner ->
        scope.launch {
            if (showSpinner) isLoading = true
            try {
                val fresh = repository.getExercises()
                if (fresh.isNotEmpty()) {
                    exercises = fresh
                }
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadExercises(exercises.isEmpty())
    }

    val muscles = remember(exercises) {
        exercises
            .mapNotNull { it.primary_muscle_name?.trim()?.takeIf { n -> n.isNotBlank() } }
            .distinct()
            .sorted()
    }

    val filteredExercises = remember(exercises, selectedMuscle) {
        if (selectedMuscle.isNullOrBlank()) exercises
        else exercises.filter {
            it.primary_muscle_name.equals(selectedMuscle, ignoreCase = true)
        }
    }

    LaunchedEffect(filteredExercises) {
        if (selectedExercise == null || filteredExercises.none { it.id == selectedExercise?.id }) {
            selectedExercise = filteredExercises.firstOrNull()
        }
    }

    LaunchedEffect(isLoading, filteredExercises.isNotEmpty(), openedVerticalDetail) {
        if (openedVerticalDetail == null) {
            delay(120)
            try {
                if (filteredExercises.isNotEmpty()) {
                    firstItemFocusRequester.requestFocus()
                } else {
                    backFocusRequester.requestFocus()
                }
            } catch (_: Exception) {
                try { backFocusRequester.requestFocus() } catch (_: Exception) {}
            }
        }
    }

    TvOrientedDialog(
        onDismissRequest = {
            if (openedVerticalDetail != null) {
                openedVerticalDetail = null
            } else {
                onClose()
            }
        }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isVertical) 10.dp else 18.dp),
            shape = RoundedCornerShape(18.dp),
            color = DarkBackground,
            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.35f))
        ) {
            if (isVertical && openedVerticalDetail != null) {
                TvExerciseFullDetailPane(
                    exercise = openedVerticalDetail!!,
                    allowVideo = isLocalOnly || subscription.features.allowVideoPlayback,
                    allowInstructions = isLocalOnly || subscription.features.allowInstructions,
                    allowSafety = isLocalOnly || subscription.features.allowSafetyRecommendations,
                    isVertical = true,
                    onBack = { openedVerticalDetail = null }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isVertical) 12.dp else 16.dp)
                ) {
                    // ENCABEZADO
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CianTech.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f)),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.FitnessCenter,
                                        contentDescription = null,
                                        tint = CianTech,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "CATÁLOGO DE EJERCICIOS",
                                    fontSize = if (isVertical) 16.sp else 19.sp,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    letterSpacing = 0.8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${filteredExercises.size} ejercicio(s) • Técnica, implementos y video 9:16",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvRemoteActionButton(
                                icon = Icons.Default.Refresh,
                                label = "Actualizar",
                                compact = true,
                                onClick = { loadExercises(true) }
                            )
                            TvRemoteActionButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                label = "Volver",
                                compact = true,
                                onClick = onClose,
                                modifier = Modifier.focusRequester(backFocusRequester)
                            )
                        }
                    }

                    // FILTROS POR GRUPO MUSCULAR
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            TvMuscleFilterChip(
                                label = "Todos (${exercises.size})",
                                isSelected = selectedMuscle == null,
                                onClick = { selectedMuscle = null }
                            )
                        }
                        items(muscles) { muscle ->
                            val count = exercises.count { it.primary_muscle_name.equals(muscle, ignoreCase = true) }
                            TvMuscleFilterChip(
                                label = "$muscle ($count)",
                                isSelected = selectedMuscle.equals(muscle, ignoreCase = true),
                                onClick = { selectedMuscle = muscle }
                            )
                        }
                    }

                    // CONTENIDO PRINCIPAL
                    if (isLoading && exercises.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = CianTech)
                                Text("Cargando ejercicios...", color = TextSecondary, fontSize = 13.sp)
                            }
                        }
                    } else if (filteredExercises.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No hay ejercicios registrados para este filtro.",
                                color = TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    } else if (isVertical) {
                        // VERTICAL: lista desplazable; al pulsar OK se abre la ficha con video 9:16
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(filteredExercises, key = { _, e -> e.id }) { idx, ex ->
                                TvExerciseListRow(
                                    exercise = ex,
                                    isSelected = selectedExercise?.id == ex.id,
                                    onFocused = { selectedExercise = ex },
                                    onClick = { openedVerticalDetail = ex },
                                    modifier = if (idx == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier
                                )
                            }
                        }
                    } else {
                        // HORIZONTAL: lista a la izquierda + detalle con video vertical 9:16 a la derecha
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(filteredExercises, key = { _, e -> e.id }) { idx, ex ->
                                    TvExerciseListRow(
                                        exercise = ex,
                                        isSelected = selectedExercise?.id == ex.id,
                                        onFocused = { selectedExercise = ex },
                                        onClick = { selectedExercise = ex },
                                        modifier = if (idx == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight(),
                                shape = RoundedCornerShape(14.dp),
                                color = DarkSurface,
                                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.25f))
                            ) {
                                selectedExercise?.let { ex ->
                                    TvExerciseFullDetailPane(
                                        exercise = ex,
                                        allowVideo = isLocalOnly || subscription.features.allowVideoPlayback,
                                        allowInstructions = isLocalOnly || subscription.features.allowInstructions,
                                        allowSafety = isLocalOnly || subscription.features.allowSafetyRecommendations,
                                        isVertical = false,
                                        onBack = null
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

@Composable
private fun TvMuscleFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = when {
            isSelected -> CianTech.copy(alpha = 0.22f)
            focused -> DarkSurfaceVariant
            else -> DarkSurface
        },
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = when {
                focused -> CianTech
                isSelected -> CianTech.copy(alpha = 0.75f)
                else -> DarkBorder
            }
        ),
        modifier = Modifier.onFocusChanged { focused = it.isFocused }
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isSelected || focused) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected || focused) CianTech else TextSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TvExerciseListRow(
    exercise: Exercise,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbUrl = TvApiClient.resolveMediaUrl(
        TvVideoThumbnailManager.resolvePersistedImageUrl(exercise.id, exercise.demo_image_url)
    )
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = when {
            focused -> CianTech.copy(alpha = 0.16f)
            isSelected -> DarkSurfaceVariant
            else -> DarkSurface
        },
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = when {
                focused -> CianTech
                isSelected -> CianTech.copy(alpha = 0.55f)
                else -> DarkBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Miniatura vertical 9:16
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(66.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (!thumbUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = exercise.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (!exercise.demo_video_url.isNullOrBlank()) Icons.Default.Videocam else Icons.Default.FitnessCenter,
                        contentDescription = null,
                        tint = CianTech.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = exercise.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
                exercise.name_en?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals(exercise.name.trim(), ignoreCase = true) }
                    ?.let { nameEn ->
                        Text(
                            text = nameEn,
                            fontSize = 10.sp,
                            fontStyle = FontStyle.Italic,
                            color = CianTech.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    exercise.primary_muscle_name?.takeIf { it.isNotBlank() }?.let { muscle ->
                        Text(
                            text = muscle,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SuccessGreen,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "• ${formatTvDifficultyLabel(exercise.difficulty_level)}",
                        fontSize = 10.sp,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (focused) CianTech else TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TvExerciseFullDetailPane(
    exercise: Exercise,
    allowVideo: Boolean,
    allowInstructions: Boolean,
    allowSafety: Boolean,
    isVertical: Boolean,
    onBack: (() -> Unit)?
) {
    val videoUrl = TvApiClient.resolveMediaUrl(exercise.demo_video_url)
    val imageUrl = TvApiClient.resolveMediaUrl(
        TvVideoThumbnailManager.resolvePersistedImageUrl(exercise.id, exercise.demo_image_url)
    )
    val equipmentNames = remember(exercise) { exercise.resolvedEquipmentNames() }
    val backBtnFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    var scrollAreaFocused by remember { mutableStateOf(false) }

    LaunchedEffect(exercise.id) {
        scrollState.scrollTo(0)
    }

    // Interceptar teclas FÍSICAS Arriba/Abajo del control (sin inversión por rotación)
    // cuando la ficha de ejercicio vertical está abierta o el panel de detalle está enfocado.
    DisposableEffect(isVertical, scrollAreaFocused, exercise.id) {
        val shouldCaptureRaw = isVertical || scrollAreaFocused
        val rawHandler: (Int) -> Boolean = { deltaPx ->
            if (!shouldCaptureRaw || scrollState.maxValue <= 0) {
                false
            } else {
                val target = (scrollState.value + deltaPx).coerceIn(0, scrollState.maxValue)
                scrollScope.launch { scrollState.animateScrollTo(target) }
                true
            }
        }
        if (shouldCaptureRaw) {
            com.kynectia.tv.system.TvExerciseScrollController.register(rawHandler)
        }
        onDispose {
            com.kynectia.tv.system.TvExerciseScrollController.unregister(rawHandler)
        }
    }

    val handleDPadScroll: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { _ ->
        // El desplazamiento se gestiona con teclas físicas Arriba/Abajo vía TvExerciseScrollController
        // para que nunca dependa de Izquierda/Derecha en orientaciones rotadas.
        false
    }

    LaunchedEffect(onBack) {
        if (onBack != null) {
            delay(100)
            try { backBtnFocus.requestFocus() } catch (_: Exception) {}
        }
    }

    if (isVertical) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent(handleDPadScroll)
                .onFocusChanged { scrollAreaFocused = it.isFocused }
                .focusable()
                .verticalScroll(scrollState)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (scrollState.maxValue > 0) "DETALLE DEL EJERCICIO • ↑/↓ Desplazar" else "DETALLE DEL EJERCICIO",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    letterSpacing = 0.6.sp
                )
                if (onBack != null) {
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "Volver a lista",
                        compact = true,
                        onClick = onBack,
                        modifier = Modifier.focusRequester(backBtnFocus)
                    )
                }
            }

            // Video / Imagen 9:16 centrado
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                TvExerciseMedia9x16(
                    videoUrl = videoUrl,
                    imageUrl = imageUrl,
                    exerciseName = exercise.name,
                    allowVideo = allowVideo
                )
            }

            TvExerciseInfoSection(
                exercise = exercise,
                equipmentNames = equipmentNames,
                allowInstructions = allowInstructions,
                allowSafety = allowSafety
            )
        }
    } else {
        // Horizontal: video vertical 9:16 completo a la izquierda + ficha técnica deslizable con D-Pad a la derecha
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                TvExerciseMedia9x16(
                    videoUrl = videoUrl,
                    imageUrl = imageUrl,
                    exerciseName = exercise.name,
                    allowVideo = allowVideo
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (scrollAreaFocused) {
                            Modifier.border(1.5.dp, CianTech.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        } else Modifier
                    )
                    .onPreviewKeyEvent(handleDPadScroll)
                    .onFocusChanged { scrollAreaFocused = it.isFocused }
                    .focusable()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (scrollState.maxValue > 0) {
                    Text(
                        text = if (scrollAreaFocused) "↑/↓ Desplazar instrucciones" else "→ Enfoca aquí y usa ↑/↓ para desplazar",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (scrollAreaFocused) CianTech else TextMuted
                    )
                }
                TvExerciseInfoSection(
                    exercise = exercise,
                    equipmentNames = equipmentNames,
                    allowInstructions = allowInstructions,
                    allowSafety = allowSafety
                )
            }
        }
    }
}

@Composable
private fun TvExerciseMedia9x16(
    videoUrl: String?,
    imageUrl: String?,
    exerciseName: String,
    allowVideo: Boolean
) {
    if (!videoUrl.isNullOrBlank() && allowVideo) {
        TvExerciseVideoPlayer(
            videoUrl = videoUrl,
            cornerRadius = 10.dp,
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
            modifier = Modifier.fillMaxSize()
        )
    } else if (!imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = imageUrl,
            contentDescription = exerciseName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Icon(
                Icons.Default.FitnessCenter,
                contentDescription = null,
                tint = CianTech.copy(alpha = 0.45f),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = if (!videoUrl.isNullOrBlank() && !allowVideo) "Video no incluido en tu plan" else "Sin video disponible",
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TvExerciseInfoSection(
    exercise: Exercise,
    equipmentNames: List<String>,
    allowInstructions: Boolean,
    allowSafety: Boolean
) {
    Text(
        text = exercise.name,
        fontSize = 19.sp,
        fontWeight = FontWeight.Black,
        color = TextPrimary,
        lineHeight = 23.sp
    )
    exercise.name_en?.trim()
        ?.takeIf { it.isNotBlank() && !it.equals(exercise.name.trim(), ignoreCase = true) }
        ?.let { nameEn ->
            Text(
                text = nameEn,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontStyle = FontStyle.Italic,
                color = CianTech.copy(alpha = 0.88f)
            )
        }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        exercise.primary_muscle_name?.takeIf { it.isNotBlank() }?.let { muscle ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SuccessGreen.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
            ) {
                Text(
                    text = muscle,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SuccessGreen,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = DarkSurfaceVariant,
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Text(
                text = formatTvDifficultyLabel(exercise.difficulty_level),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }

    TvEquipmentBadge(
        exerciseName = exercise.name,
        equipmentNames = equipmentNames,
        glassStyle = false,
        compact = true
    )

    if (!exercise.description.isNullOrBlank()) {
        Text(
            text = exercise.description,
            fontSize = 12.sp,
            color = TextSecondary,
            lineHeight = 17.sp
        )
    }

    if (allowInstructions && !exercise.execution_instructions.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = CianTech.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "INSTRUCCIONES DE EJECUCIÓN",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    letterSpacing = 0.7.sp
                )
                Text(
                    text = exercise.execution_instructions,
                    fontSize = 11.5.sp,
                    color = TextPrimary,
                    lineHeight = 16.5.sp
                )
            }
        }
    }

    if (allowSafety && !exercise.safety_recommendations.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = WarningAmber.copy(alpha = 0.09f),
            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "SEGURIDAD Y POSTURA",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = WarningAmber,
                    letterSpacing = 0.7.sp
                )
                Text(
                    text = exercise.safety_recommendations,
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    lineHeight = 16.5.sp
                )
            }
        }
    }
}

private fun formatTvDifficultyLabel(raw: String): String {
    return when (raw.lowercase()) {
        "beginner" -> "Principiante"
        "intermediate" -> "Intermedio"
        "advanced" -> "Avanzado"
        else -> raw.replaceFirstChar { it.uppercase() }
    }
}
