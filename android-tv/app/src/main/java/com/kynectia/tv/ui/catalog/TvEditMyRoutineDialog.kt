package com.kynectia.tv.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.data.*
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Diálogo D-Pad para modificar una rutina que está dentro de "Mis Rutinas"
 * (añadir o quitar ejercicios y ajustar series/repeticiones).
 * El backend clona automáticamente la rutina base en una copia privada del usuario
 * para no alterar jamás las rutinas predefinidas.
 */
@Composable
fun TvEditMyRoutineDialog(
    routine: WorkoutRoutine,
    onSaved: (WorkoutRoutine) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isVertical = LocalTvOrientation.current.isVerticalLayout
    val scope = rememberCoroutineScope()
    val repository = remember { TvTrainingRepository(context.applicationContext) }

    var editableExercises by remember(routine.id) {
        mutableStateOf(
            routine.exercises.sortedBy { it.sequence_order }.toList()
        )
    }
    var catalogExercises by remember {
        mutableStateOf(TvOfflineCacheStorage.getCachedExercises().orEmpty())
    }
    var showAddPicker by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val saveBtnFocus = remember { FocusRequester() }
    val addBtnFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (catalogExercises.isEmpty()) {
            val fetched = repository.getExercises()
            if (fetched.isNotEmpty()) catalogExercises = fetched
        }
        if (editableExercises.isEmpty()) {
            val full = repository.getWorkoutDetail(routine.id)
            if (full != null && full.exercises.isNotEmpty()) {
                editableExercises = full.exercises.sortedBy { it.sequence_order }
            }
        }
        delay(100)
        try { addBtnFocus.requestFocus() } catch (_: Exception) {}
    }

    val handleSave: () -> Unit = {
        if (editableExercises.isEmpty()) {
            errorMsg = "La rutina debe tener al menos un ejercicio."
        } else if (!saving) {
            saving = true
            errorMsg = null
            scope.launch {
                val payload = editableExercises.mapIndexed { idx, ex ->
                    TvUpdateMyRoutineExerciseItem(
                        exerciseId = ex.exercise_id,
                        sequenceOrder = idx + 1,
                        sets = ex.sets.coerceAtLeast(1),
                        reps = ex.reps.coerceAtLeast(1),
                        durationSeconds = (ex.duration_seconds ?: 0).coerceAtLeast(0),
                        restSeconds = ex.rest_seconds.coerceAtLeast(0),
                        recommendedWeightKg = ex.recommended_weight_kg ?: 0.0,
                        specificInstructions = ex.specific_instructions
                    )
                }
                val saved = repository.updateMyRoutineExercises(
                    userId = TvSessionStorage.getAthleteId(),
                    routineId = routine.id,
                    name = routine.name,
                    exercises = payload
                )
                saving = false
                if (saved != null) {
                    onSaved(saved)
                } else {
                    errorMsg = "No se pudo guardar la rutina. Verifica la conexión con el servidor."
                }
            }
        }
    }

    TvOrientedDialog(
        onDismissRequest = {
            if (showAddPicker) showAddPicker = false else onDismiss()
        }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isVertical) 10.dp else 20.dp),
            shape = RoundedCornerShape(18.dp),
            color = DarkBackground,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isVertical) 12.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // CABECERA
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (showAddPicker) "AÑADIR EJERCICIO" else "EDITAR MI RUTINA",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = routine.name,
                            fontSize = if (isVertical) 16.sp else 19.sp,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Los cambios solo afectan tu copia en Mis Rutinas; la rutina base no se modifica.",
                            fontSize = 10.5.sp,
                            color = TextSecondary,
                            maxLines = 2
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    if (showAddPicker) {
                        TvRemoteActionButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            label = "Volver",
                            compact = true,
                            onClick = { showAddPicker = false }
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvRemoteActionButton(
                                icon = Icons.Default.Add,
                                label = "Añadir",
                                compact = true,
                                onClick = { showAddPicker = true },
                                modifier = Modifier.focusRequester(addBtnFocus)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Check,
                                label = if (saving) "Guardando..." else "Guardar",
                                isPrimary = true,
                                compact = true,
                                onClick = handleSave,
                                modifier = Modifier.focusRequester(saveBtnFocus)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cerrar",
                                compact = true,
                                onClick = onDismiss
                            )
                        }
                    }
                }

                if (!errorMsg.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0x33EF4444),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = errorMsg!!,
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (showAddPicker) {
                    val alreadyIds = remember(editableExercises) {
                        editableExercises.map { it.exercise_id }.toSet()
                    }
                    if (catalogExercises.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CianTech)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(catalogExercises, key = { it.id }) { ex ->
                                val alreadyIn = alreadyIds.contains(ex.id)
                                var focused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = {
                                        val nextSeq = editableExercises.size + 1
                                        editableExercises = editableExercises + RoutineExerciseDetail(
                                            id = -(System.currentTimeMillis() % 100000L).toInt(),
                                            sequence_order = nextSeq,
                                            sets = 3,
                                            reps = 10,
                                            rest_seconds = 60,
                                            exercise_id = ex.id,
                                            exercise_name = ex.name,
                                            exercise_name_en = ex.name_en,
                                            difficulty_level = ex.difficulty_level,
                                            exercise_type = ex.exercise_type,
                                            demo_image_url = ex.demo_image_url,
                                            demo_video_url = ex.demo_video_url,
                                            execution_instructions = ex.execution_instructions,
                                            safety_recommendations = ex.safety_recommendations,
                                            equipment_names = ex.resolvedEquipmentNames()
                                        )
                                        showAddPicker = false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (focused) CianTech.copy(alpha = 0.16f) else DarkSurface,
                                    border = BorderStroke(if (focused) 2.dp else 1.dp, if (focused) CianTech else DarkBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { focused = it.isFocused }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ex.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            ex.name_en?.takeIf { it.isNotBlank() }?.let {
                                                Text(it, color = CianTech.copy(alpha = 0.85f), fontSize = 11.sp, fontStyle = FontStyle.Italic, maxLines = 1)
                                            }
                                            ex.primary_muscle_name?.takeIf { it.isNotBlank() }?.let { muscle ->
                                                Surface(
                                                    onClick = {
                                                        com.kynectia.tv.ui.common.TvCatalogInfoController.openMuscle(
                                                            muscle,
                                                            ex.primary_muscle_group_id
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = SuccessGreen.copy(alpha = 0.12f),
                                                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                                                    modifier = Modifier.padding(top = 2.dp)
                                                ) {
                                                    Text(
                                                        muscle,
                                                        color = SuccessGreen,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (alreadyIn) "Ya incluido • + Añadir" else "+ Añadir",
                                            color = if (focused) CianTech else TextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (editableExercises.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Esta rutina no tiene ejercicios. Pulsa \"Añadir\" para agregar uno.",
                                color = TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(editableExercises) { idx, item ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = DarkSurface,
                                    border = BorderStroke(1.dp, DarkBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "${idx + 1}.",
                                                color = CianTech,
                                                fontWeight = FontWeight.Black,
                                                fontSize = 14.sp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.exercise_name ?: "Ejercicio #${item.exercise_id}",
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                item.exercise_name_en?.takeIf { it.isNotBlank() }?.let {
                                                    Text(it, color = CianTech.copy(alpha = 0.8f), fontSize = 10.sp, fontStyle = FontStyle.Italic, maxLines = 1)
                                                }
                                            }
                                            TvRemoteActionButton(
                                                icon = Icons.Default.DeleteOutline,
                                                label = "Quitar",
                                                compact = true,
                                                onClick = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated.removeAt(idx)
                                                    editableExercises = updated.mapIndexed { i, e -> e.copy(sequence_order = i + 1) }
                                                }
                                            )
                                        }

                                        // Controles compactos de Series, Repeticiones y Descanso
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TvNumericStepControl(
                                                label = "Series",
                                                valueText = "${item.sets}",
                                                onDecrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(sets = (item.sets - 1).coerceAtLeast(1))
                                                    editableExercises = updated
                                                },
                                                onIncrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(sets = (item.sets + 1).coerceAtMost(20))
                                                    editableExercises = updated
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            TvNumericStepControl(
                                                label = "Reps",
                                                valueText = "${item.reps}",
                                                onDecrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(reps = (item.reps - 1).coerceAtLeast(1))
                                                    editableExercises = updated
                                                },
                                                onIncrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(reps = (item.reps + 1).coerceAtMost(100))
                                                    editableExercises = updated
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            TvNumericStepControl(
                                                label = "Descanso",
                                                valueText = "${item.rest_seconds}s",
                                                onDecrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(rest_seconds = (item.rest_seconds - 15).coerceAtLeast(0))
                                                    editableExercises = updated
                                                },
                                                onIncrease = {
                                                    val updated = editableExercises.toMutableList()
                                                    updated[idx] = item.copy(rest_seconds = (item.rest_seconds + 15).coerceAtMost(600))
                                                    editableExercises = updated
                                                },
                                                modifier = Modifier.weight(1.15f)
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
private fun TvNumericStepControl(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = DarkBackground,
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label.uppercase(),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TvRemoteActionButton(
                    icon = Icons.Default.Remove,
                    label = "",
                    compact = true,
                    onClick = onDecrease
                )
                Text(
                    text = valueText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Black,
                    color = CianTech,
                    maxLines = 1
                )
                TvRemoteActionButton(
                    icon = Icons.Default.Add,
                    label = "",
                    compact = true,
                    onClick = onIncrease
                )
            }
        }
    }
}
