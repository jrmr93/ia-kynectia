package com.kynectia.tv.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.data.WorkoutRoutine
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import com.kynectia.tv.ui.common.tvDirFocus
import com.kynectia.tv.ui.common.tvDirKeyJump
import com.kynectia.tv.ui.workout.TvEquipmentBadge
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import com.kynectia.tv.utils.TvVideoThumbnailManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Modal principal para explorar y filtrar las rutinas en Android TV.
 * Al presionar OK sobre una rutina se abre un sub-modal dedicado exclusivamente
 * a esa rutina con su portada, acciones (Iniciar, Mis Rutinas, Editar, Subir/Bajar)
 * y la lista completa de ejercicios.
 */
@Composable
fun TvRoutinesBrowserDialog(
    routines: List<WorkoutRoutine>,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isPaired: Boolean,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    initialRoutine: WorkoutRoutine? = null,
    reorderingRoutineId: Int? = null,
    hasNestedModalOpen: Boolean = false,
    onFilterChange: (String?, String?) -> Unit,
    onRoutineSelected: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onToggleMyRoutine: (Int) -> Unit,
    onMoveMyRoutine: (Int, Int) -> Unit,
    onEditMyRoutine: (WorkoutRoutine) -> Unit,
    onLongPressOutsideMyRoutines: (WorkoutRoutine) -> Unit,
    onStartReorderRoutine: (Int) -> Unit,
    onStopReorderRoutine: () -> Unit,
    onClose: () -> Unit
) {
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val navScope = rememberCoroutineScope()
    val routinesListState = rememberLazyListState()

    var openedDetailRoutine by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var lastFocusedRoutineId by remember { mutableStateOf(initialRoutine?.id) }

    val backFocusRequester = remember { FocusRequester() }
    val firstFilterFocusRequester = remember { FocusRequester() }
    val selectedFilterFocusRequester = remember { FocusRequester() }
    val firstCardFocusRequester = remember { FocusRequester() }
    val cardRequesters = remember { mutableMapOf<Int, FocusRequester>() }

    val selectedFilterIdx = filterOptions.indexOfFirst { (_, pair) ->
        selectedCategory == pair.first && selectedDifficulty == pair.second
    }.takeIf { it >= 0 } ?: 0

    // Sincroniza el sub-modal si la rutina fue editada o reordenada
    LaunchedEffect(routines) {
        openedDetailRoutine?.let { current ->
            val updated = routines.find { it.id == current.id }
            if (updated != null) {
                openedDetailRoutine = updated
            } else {
                openedDetailRoutine = null
            }
        }
    }

    LaunchedEffect(selectedCategory, selectedDifficulty) {
        routinesListState.scrollToItem(0)
    }

    // Foco inicial y restauración al volver desde el sub-modal de detalle
    LaunchedEffect(openedDetailRoutine == null, routines.isNotEmpty(), hasNestedModalOpen) {
        if (openedDetailRoutine == null && !hasNestedModalOpen && reorderingRoutineId == null) {
            delay(110)
            val restoreId = lastFocusedRoutineId
            val restoreIdx = if (restoreId != null) routines.indexOfFirst { it.id == restoreId } else -1
            if (restoreIdx >= 0) {
                routinesListState.scrollToItem(restoreIdx)
                delay(30)
                val req = cardRequesters[restoreId]
                if (req == null || !req.safeRequestFocus()) {
                    if (!firstCardFocusRequester.safeRequestFocus()) {
                        selectedFilterFocusRequester.safeRequestFocus()
                    }
                }
            } else if (routines.isNotEmpty()) {
                if (!firstCardFocusRequester.safeRequestFocus()) {
                    selectedFilterFocusRequester.safeRequestFocus()
                }
            } else {
                if (!selectedFilterFocusRequester.safeRequestFocus()) {
                    if (!firstFilterFocusRequester.safeRequestFocus()) {
                        backFocusRequester.safeRequestFocus()
                    }
                }
            }
        }
    }

    // Mantener foco en la rutina que está siendo reordenada
    LaunchedEffect(routines.map { it.id }, reorderingRoutineId) {
        val targetId = reorderingRoutineId
        if (targetId != null && openedDetailRoutine == null) {
            delay(45)
            cardRequesters[targetId]?.safeRequestFocus()
        }
    }

    val focusActiveFilter: () -> Unit = {
        if (!selectedFilterFocusRequester.safeRequestFocus()) {
            firstFilterFocusRequester.safeRequestFocus()
        }
    }

    val jumpToRoutine: (Int) -> Unit = { targetIdx ->
        if (routines.isNotEmpty()) {
            val safeIdx = targetIdx.coerceIn(0, routines.lastIndex)
            val targetId = routines[safeIdx].id
            navScope.launch {
                routinesListState.scrollToItem(safeIdx)
                delay(35)
                val req = cardRequesters[targetId]
                if (req == null || !req.safeRequestFocus()) {
                    firstCardFocusRequester.safeRequestFocus()
                }
            }
        }
    }

    val isMyFilterList = selectedCategory.equals("Mis Rutinas", ignoreCase = true)

    var selectedDetailExercise by remember { mutableStateOf<com.kynectia.tv.data.Exercise?>(null) }

    TvOrientedDialog(
        onDismissRequest = {
            when {
                selectedDetailExercise != null -> selectedDetailExercise = null
                openedDetailRoutine != null -> openedDetailRoutine = null
                reorderingRoutineId != null -> onStopReorderRoutine()
                else -> onClose()
            }
        }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isVertical) 10.dp else 18.dp),
            shape = RoundedCornerShape(18.dp),
            color = DarkBackground,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.45f))
        ) {
            val currentRoutine = openedDetailRoutine
            if (currentRoutine != null) {
                TvRoutineDetailSubmenuModal(
                    routine = currentRoutine,
                    isInMyFilter = isMyFilterList,
                    hasNestedModalOpen = hasNestedModalOpen,
                    selectedDetailExercise = selectedDetailExercise,
                    onSelectDetailExercise = { selectedDetailExercise = it },
                    onStartRoutine = {
                        selectedDetailExercise = null
                        openedDetailRoutine = null
                        onClose()
                        onStartRoutine(currentRoutine)
                    },
                    onToggleMyRoutine = { onToggleMyRoutine(currentRoutine.id) },
                    onMoveMyRoutine = { delta -> onMoveMyRoutine(currentRoutine.id, delta) },
                    onEditMyRoutine = { onEditMyRoutine(currentRoutine) },
                    onDismiss = {
                        selectedDetailExercise = null
                        openedDetailRoutine = null
                    }
                )
            } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isVertical) 12.dp else 18.dp)
            ) {
                // ENCABEZADO DEL MODAL DE RUTINAS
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
                            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.5f)),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.FormatListBulleted,
                                    contentDescription = null,
                                    tint = CianTech,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = if (isMyFilterList) "MIS RUTINAS" else "CATÁLOGO DE RUTINAS",
                                fontSize = if (isVertical) 16.sp else 19.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${routines.size} rutina(s) • Pulsa OK para ver sus ejercicios y opciones",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "Volver",
                        compact = true,
                        onClick = {
                            if (reorderingRoutineId != null) onStopReorderRoutine()
                            onClose()
                        },
                        modifier = Modifier
                            .focusRequester(backFocusRequester)
                            .tvDirFocus(down = selectedFilterFocusRequester)
                            .tvDirKeyJump(onDown = focusActiveFilter)
                    )
                }

                // CHIPS DE FILTRO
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
                                .then(if (idx == selectedFilterIdx) Modifier.focusRequester(selectedFilterFocusRequester) else Modifier)
                                .tvDirFocus(
                                    up = backFocusRequester,
                                    down = if (routines.isNotEmpty()) firstCardFocusRequester else null
                                )
                                .tvDirKeyJump(
                                    onUp = { backFocusRequester.safeRequestFocus() },
                                    onDown = if (routines.isNotEmpty()) { { jumpToRoutine(0) } } else null
                                )
                        )
                    }
                }

                // AVISO DE REORDENAR EN MIS RUTINAS
                if (isMyFilterList && routines.size > 1) {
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
                                    "MODO REORDENAR • Pulsa ↑ / ↓ para mover • OK o Atrás para guardar"
                                } else {
                                    "Mantén OK sobre una rutina para moverla de posición"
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

                // LISTA DE RUTINAS
                if (routines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(52.dp)
                            )
                            Text(
                                text = if (!isPaired && selectedCategory == null && selectedDifficulty == null) {
                                    "Aún no hay rutinas guardadas en la TV.\nVincula un teléfono una vez para descargarlas localmente."
                                } else if (isMyFilterList) {
                                    "No tienes rutinas en \"Mis Rutinas\".\nCambia a \"Todas\" y mantén presionado OK sobre una rutina para agregarla."
                                } else {
                                    "No se encontraron rutinas para este filtro."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = routinesListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(if (isVertical) 9.dp else 11.dp)
                    ) {
                        itemsIndexed(routines, key = { _, r -> r.id }) { index, routine ->
                            val stableReq = cardRequesters.getOrPut(routine.id) { FocusRequester() }
                            val isThisReordering = reorderingRoutineId == routine.id
                            val cardModifier = Modifier
                                .focusRequester(stableReq)
                                .then(if (index == 0) Modifier.focusRequester(firstCardFocusRequester) else Modifier)
                                .focusProperties {
                                    canFocus = reorderingRoutineId == null || isThisReordering
                                }
                                .then(
                                    if (reorderingRoutineId == null) {
                                        Modifier
                                            .then(
                                                if (index == 0) Modifier.tvDirFocus(up = selectedFilterFocusRequester)
                                                else Modifier
                                            )
                                            .tvDirKeyJump(
                                                onUp = {
                                                    if (index == 0) focusActiveFilter()
                                                    else jumpToRoutine(index - 1)
                                                },
                                                onDown = if (index < routines.lastIndex) {
                                                    { jumpToRoutine(index + 1) }
                                                } else null
                                            )
                                    } else Modifier
                                )

                            if (isVertical) {
                                TvRoutineCompactVerticalCard(
                                    routine = routine,
                                    isSelected = lastFocusedRoutineId == routine.id,
                                    orderNumber = if (isMyFilterList) index + 1 else null,
                                    isReorderable = isMyFilterList && routines.size > 1,
                                    isReordering = isThisReordering,
                                    onStartReorder = { onStartReorderRoutine(routine.id) },
                                    onStopReorder = onStopReorderRoutine,
                                    onLongPressMenu = if (!isMyFilterList) { { onLongPressOutsideMyRoutines(routine) } } else null,
                                    onMoveUp = { if (index > 0) onMoveMyRoutine(routine.id, -1) },
                                    onMoveDown = { if (index < routines.lastIndex) onMoveMyRoutine(routine.id, 1) },
                                    onFocused = {
                                        lastFocusedRoutineId = routine.id
                                        onRoutineSelected(routine)
                                    },
                                    onActionClick = {
                                        lastFocusedRoutineId = routine.id
                                        onRoutineSelected(routine)
                                        openedDetailRoutine = routine
                                    },
                                    modifier = cardModifier
                                )
                            } else {
                                TvRoutineCard(
                                    routine = routine,
                                    isSelected = lastFocusedRoutineId == routine.id,
                                    orderNumber = if (isMyFilterList) index + 1 else null,
                                    isReorderable = isMyFilterList && routines.size > 1,
                                    isReordering = isThisReordering,
                                    onStartReorder = { onStartReorderRoutine(routine.id) },
                                    onStopReorder = onStopReorderRoutine,
                                    onLongPressMenu = if (!isMyFilterList) { { onLongPressOutsideMyRoutines(routine) } } else null,
                                    onMoveUp = { if (index > 0) onMoveMyRoutine(routine.id, -1) },
                                    onMoveDown = { if (index < routines.lastIndex) onMoveMyRoutine(routine.id, 1) },
                                    onFocused = {
                                        lastFocusedRoutineId = routine.id
                                        onRoutineSelected(routine)
                                    },
                                    onActionClick = {
                                        lastFocusedRoutineId = routine.id
                                        onRoutineSelected(routine)
                                        openedDetailRoutine = routine
                                    },
                                    modifier = cardModifier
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
private fun TvRoutineDetailSubmenuModal(
    routine: WorkoutRoutine,
    isInMyFilter: Boolean,
    hasNestedModalOpen: Boolean,
    selectedDetailExercise: com.kynectia.tv.data.Exercise?,
    onSelectDetailExercise: (com.kynectia.tv.data.Exercise?) -> Unit,
    onStartRoutine: () -> Unit,
    onToggleMyRoutine: () -> Unit,
    onMoveMyRoutine: (Int) -> Unit,
    onEditMyRoutine: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val myState by TvTrainingRepository.myRoutinesState.collectAsState()
    val isInMyRoutines = myState.routineIds.contains(routine.id) || myState.baseRoutineIds.contains(routine.id)
    val myIdx = myState.routineIds.indexOf(routine.id)
    val canMoveUp = isInMyFilter && myIdx > 0
    val canMoveDown = isInMyFilter && myIdx >= 0 && myIdx < myState.routineIds.lastIndex

    val startFocus = remember { FocusRequester() }
    val firstExFocus = remember { FocusRequester() }
    val exercisesListState = rememberLazyListState()
    val exerciseRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(routine.id, hasNestedModalOpen, selectedDetailExercise) {
        if (!hasNestedModalOpen && selectedDetailExercise == null) {
            delay(110)
            startFocus.safeRequestFocus()
        }
    }

    val jumpToEx: (Int) -> Unit = { idx ->
        if (routine.exercises.isNotEmpty()) {
            val safeIdx = idx.coerceIn(0, routine.exercises.lastIndex)
            scope.launch {
                exercisesListState.scrollToItem(safeIdx)
                delay(35)
                val req = exerciseRequesters[safeIdx]
                if (req == null || !req.safeRequestFocus()) {
                    firstExFocus.safeRequestFocus()
                }
            }
        }
    }

    val resolvedCover = remember(routine.cover_image_url) {
        TvApiClient.resolveMediaUrl(routine.cover_image_url)
    }

    val activeDetail = selectedDetailExercise
    if (activeDetail != null) {
        val subFeatures = com.kynectia.tv.data.TvTrainingRepository.userSubscription.collectAsState().value.features
        TvExerciseFullDetailPane(
            exercise = activeDetail,
            allowVideo = subFeatures.allowVideoPlayback,
            allowInstructions = subFeatures.allowInstructions,
            allowSafety = subFeatures.allowSafetyRecommendations,
            isVertical = isVertical,
            onBack = { onSelectDetailExercise(null) }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
                // PORTADA SUPERIOR CON DEGRADADO
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isVertical) 125.dp else 135.dp)
                ) {
                    if (!resolvedCover.isNullOrBlank()) {
                        AsyncImage(
                            model = resolvedCover,
                            contentDescription = routine.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF0E1D34), Color(0xFF0B253A), DarkSurface)
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x44050B14), Color(0xEE0D1420))
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = CianTech.copy(alpha = 0.24f),
                                    border = BorderStroke(1.dp, CianTech)
                                ) {
                                    Text(
                                        text = routine.category.uppercase(),
                                        color = CianTech,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = when (routine.difficulty_level.lowercase()) {
                                        "advanced" -> KynectiaOrange
                                        "intermediate" -> Color(0xFFF59E0B)
                                        else -> SuccessGreen
                                    }
                                ) {
                                    Text(
                                        text = when (routine.difficulty_level.lowercase()) {
                                            "beginner" -> "PRINCIPIANTE"
                                            "intermediate" -> "INTERMEDIO"
                                            "advanced" -> "AVANZADO"
                                            else -> routine.difficulty_level.uppercase()
                                        },
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (isInMyRoutines) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = SuccessGreen.copy(alpha = 0.24f),
                                        border = BorderStroke(1.dp, SuccessGreen)
                                    ) {
                                        Text(
                                            text = "EN MIS RUTINAS",
                                            color = SuccessGreen,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${routine.estimated_duration_minutes} min • ${routine.exercises.size} ejercicios",
                                    color = Color(0xFFD5E1F2),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Column {
                            Text(
                                text = routine.name,
                                fontSize = if (isVertical) 18.sp else 22.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!routine.description.isNullOrBlank()) {
                                Text(
                                    text = routine.description,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFD5E1F2),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // BARRA DE ACCIONES DEL SUB-MENÚ
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkBackground.copy(alpha = 0.65f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "Iniciar",
                        isPrimary = true,
                        compact = true,
                        onClick = onStartRoutine,
                        modifier = Modifier
                            .focusRequester(startFocus)
                            .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                            .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                    )

                    if (!isInMyFilter && !routine.is_custom) {
                        TvRemoteActionButton(
                            icon = if (isInMyRoutines) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                            label = if (isInMyRoutines) "En Mis Rutinas" else "+ Mis Rutinas",
                            contentColor = if (isInMyRoutines) SuccessGreen else CianTech,
                            compact = true,
                            onClick = onToggleMyRoutine,
                            modifier = Modifier
                                .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                                .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                        )
                    }

                    if (isInMyFilter) {
                        TvRemoteActionButton(
                            icon = Icons.Default.Edit,
                            label = "Editar",
                            contentColor = CianTech,
                            compact = true,
                            onClick = onEditMyRoutine,
                            modifier = Modifier
                                .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                                .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                        )
                        if (canMoveUp) {
                            TvRemoteActionButton(
                                icon = Icons.Default.KeyboardArrowUp,
                                label = "Subir",
                                contentColor = CianTech,
                                compact = true,
                                onClick = { onMoveMyRoutine(-1) },
                                modifier = Modifier
                                    .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                                    .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                            )
                        }
                        if (canMoveDown) {
                            TvRemoteActionButton(
                                icon = Icons.Default.KeyboardArrowDown,
                                label = "Bajar",
                                contentColor = CianTech,
                                compact = true,
                                onClick = { onMoveMyRoutine(1) },
                                modifier = Modifier
                                    .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                                    .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "Volver",
                        compact = true,
                        onClick = onDismiss,
                        modifier = Modifier
                            .tvDirFocus(down = if (routine.exercises.isNotEmpty()) firstExFocus else null)
                            .tvDirKeyJump(onDown = if (routine.exercises.isNotEmpty()) { { jumpToEx(0) } } else null)
                    )
                }

                // LISTA COMPLETA DE EJERCICIOS
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "EJERCICIOS DE LA RUTINA (${routine.exercises.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.9.sp
                    )

                    if (routine.exercises.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Esta rutina aún no tiene ejercicios asignados.",
                                color = TextMuted,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            state = exercisesListState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(routine.exercises) { idx, ex ->
                                val capturedThumb = TvVideoThumbnailManager.capturedThumbnails[ex.exercise_id]
                                val thumbModel = TvVideoThumbnailManager.resolveEffectiveImageUrl(
                                    exerciseId = ex.exercise_id,
                                    demoImageUrl = ex.demo_image_url ?: capturedThumb
                                )
                                LaunchedEffect(ex.exercise_id, ex.demo_image_url, ex.demo_video_url) {
                                    if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                                        TvVideoThumbnailManager.ensureThumbnailFromVideo(
                                            context = context,
                                            exerciseId = ex.exercise_id,
                                            demoImageUrl = ex.demo_image_url,
                                            demoVideoUrl = ex.demo_video_url
                                        )
                                    }
                                }
                                var exFocused by remember { mutableStateOf(false) }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (exFocused) Color(0xFF13263A) else DarkSurfaceVariant,
                                    border = BorderStroke(
                                        width = if (exFocused) 2.dp else 1.dp,
                                        color = if (exFocused) Color.White else DarkBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(exerciseRequesters.getOrPut(idx) { FocusRequester() })
                                        .then(if (idx == 0) Modifier.focusRequester(firstExFocus) else Modifier)
                                        .tvDirFocus(up = if (idx == 0) startFocus else null)
                                        .tvDirKeyJump(
                                            onUp = {
                                                if (idx == 0) startFocus.safeRequestFocus()
                                                else jumpToEx(idx - 1)
                                            },
                                            onDown = if (idx < routine.exercises.lastIndex) {
                                                { jumpToEx(idx + 1) }
                                            } else null
                                        )
                                        .onFocusChanged { exFocused = it.isFocused }
                                        .focusable()
                                        .clickable {
                                            scope.launch {
                                                val fallback = com.kynectia.tv.data.Exercise(
                                                    id = ex.exercise_id,
                                                    name = ex.exercise_name ?: "Ejercicio",
                                                    name_en = ex.exercise_name_en,
                                                    description = ex.specific_instructions,
                                                    execution_instructions = ex.execution_instructions,
                                                    difficulty_level = ex.difficulty_level ?: "intermediate",
                                                    exercise_type = ex.exercise_type ?: "strength",
                                                    demo_image_url = ex.demo_image_url,
                                                    demo_video_url = ex.demo_video_url,
                                                    safety_recommendations = ex.safety_recommendations,
                                                    equipment_names = ex.equipment_names
                                                )
                                                val cached = com.kynectia.tv.data.TvOfflineCacheStorage.getCachedExercises()
                                                var match = cached?.find { it.id == ex.exercise_id }
                                                    ?: cached?.find { it.name.equals(ex.exercise_name ?: "", ignoreCase = true) }
                                                if (match == null) {
                                                    try {
                                                        val remote = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            TvApiClient.getService().getExercises(limit = 300).data.orEmpty()
                                                        }
                                                        if (remote.isNotEmpty()) {
                                                            match = remote.find { it.id == ex.exercise_id }
                                                                ?: remote.find { it.name.equals(ex.exercise_name ?: "", ignoreCase = true) }
                                                        }
                                                    } catch (_: Exception) {}
                                                }
                                                onSelectDetailExercise(match ?: fallback)
                                            }
                                        }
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
                                                    .size(58.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .border(1.dp, DarkBorder, RoundedCornerShape(10.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(58.dp)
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
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "#${idx + 1} ${ex.exercise_name ?: "Ejercicio"}",
                                                fontWeight = FontWeight.Black,
                                                fontSize = 14.sp,
                                                color = if (exFocused) Blanco else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!ex.exercise_name_en.isNullOrBlank()) {
                                                Text(
                                                    text = ex.exercise_name_en,
                                                    fontSize = 11.sp,
                                                    fontStyle = FontStyle.Italic,
                                                    color = CianTech.copy(alpha = 0.85f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TvSubmenuStatPill(
                                                    text = "${ex.sets} × ${ex.reps}",
                                                    color = KynectiaLime
                                                )
                                                TvSubmenuStatPill(
                                                    text = "${ex.rest_seconds} s desc.",
                                                    color = CianTech
                                                )
                                                val weightLabel = ex.recommended_weight_kg
                                                    ?.takeIf { it > 0.0 }
                                                    ?.let { w ->
                                                        val formatted = if (w % 1.0 == 0.0) w.toInt().toString() else w.toString()
                                                        "$formatted kg"
                                                    } ?: "Autocarga"
                                                TvSubmenuStatPill(
                                                    text = weightLabel,
                                                    color = Color(0xFFF59E0B)
                                                )
                                            }
                                            if (ex.equipment_names.isNotEmpty()) {
                                                TvEquipmentBadge(
                                                    exerciseName = ex.exercise_name ?: "",
                                                    equipmentNames = ex.equipment_names,
                                                    glassStyle = false,
                                                    compact = true
                                                )
                                            }
                                            if (!ex.specific_instructions.isNullOrBlank()) {
                                                Text(
                                                    text = ex.specific_instructions,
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
}

@Composable
private fun TvSubmenuStatPill(
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            maxLines = 1,
            softWrap = false
        )
    }
}
