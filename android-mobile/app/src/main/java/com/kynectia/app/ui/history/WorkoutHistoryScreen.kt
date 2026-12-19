package com.kynectia.app.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.kynectia.app.data.model.WorkoutHistoryItem
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import kotlinx.coroutines.launch

private fun formatDateTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "Reciente"
    return try {
        val clean = raw.replace("T", " ").substringBefore(".")
        if (clean.length >= 16) clean.substring(0, 16) else clean
    } catch (_: Exception) {
        raw
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutHistoryScreen(
    repository: TrainingRepository,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var historyItems by remember { mutableStateOf<List<WorkoutHistoryItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var expandedSessionId by remember { mutableStateOf<Int?>(null) }
    var sessionToDelete by remember { mutableStateOf<WorkoutHistoryItem?>(null) }
    var isDeleting by remember { mutableStateOf(false) }

    fun loadHistory() {
        isLoading = true
        coroutineScope.launch {
            try {
                historyItems = repository.getWorkoutHistory()
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadHistory()
    }

    if (sessionToDelete != null) {
        AlertDialog(
            onDismissRequest = { if (!isDeleting) sessionToDelete = null },
            title = {
                Text("¿Eliminar sesión?", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "¿Deseas eliminar el registro de \"${sessionToDelete?.routine_name}\" del historial? Esta acción no se puede deshacer.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val session = sessionToDelete ?: return@Button
                        isDeleting = true
                        coroutineScope.launch {
                            try {
                                val ok = repository.deleteWorkoutSession(session.id)
                                if (ok) {
                                    historyItems = historyItems.filter { it.id != session.id }
                                }
                            } finally {
                                isDeleting = false
                                sessionToDelete = null
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Blanco),
                    enabled = !isDeleting
                ) {
                    Text(if (isDeleting) "Borrando..." else "Eliminar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { sessionToDelete = null },
                    enabled = !isDeleting
                ) {
                    Text("Cancelar", color = TextSecondary)
                }
            },
            containerColor = DarkSurface,
            shape = RoundedCornerShape(16.dp)
        )
    }

    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KynectiaBrandLogo(size = 28.dp, showText = true, horizontal = true)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "HISTORIAL",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            color = CianTech,
                            letterSpacing = 1.sp
                        )
                    }
                },
                actions = {
                    if (isTvConnected) {
                        IconButton(onClick = { TvCastManager.rotateTvScreen(context) }) {
                            Icon(
                                Icons.Default.ScreenRotation,
                                contentDescription = "Girar Pantalla TV",
                                tint = CianTech
                            )
                        }
                    }
                    IconButton(onClick = { loadHistory() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Recargar historial", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground,
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = KynectiaLime)
            }
        } else if (historyItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(DarkSurfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Sin entrenamientos completados",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Completa tu primera sesión de entrenamiento para registrar tu historial de pesos, repeticiones y descansos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { loadHistory() },
                        colors = ButtonDefaults.buttonColors(containerColor = DarkSurfaceVariant, contentColor = TextPrimary)
                    ) {
                        Text("Actualizar")
                    }
                }
            }
        } else {
            val totalWorkouts = historyItems.size
            val totalVolume = historyItems.sumOf { it.total_volume_kg }
            val totalSets = historyItems.sumOf { it.total_sets_completed }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Tarjeta de Resumen Global de Progreso
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = DarkSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "RESUMEN DE PROGRESO",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = KynectiaLime,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(text = "$totalWorkouts", fontSize = 22.sp, fontWeight = FontWeight.Black, color = TextPrimary)
                                    Text(text = "Sesiones", fontSize = 11.sp, color = TextSecondary)
                                }
                                Column {
                                    Text(text = "${totalVolume.toInt()} kg", fontSize = 22.sp, fontWeight = FontWeight.Black, color = CianTech)
                                    Text(text = "Volumen Total", fontSize = 11.sp, color = TextSecondary)
                                }
                                Column {
                                    Text(text = "$totalSets", fontSize = 22.sp, fontWeight = FontWeight.Black, color = KynectiaLime)
                                    Text(text = "Series Hechas", fontSize = 11.sp, color = TextSecondary)
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "HISTORIAL DE SESIONES ($totalWorkouts)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                    )
                }

                items(historyItems, key = { it.id }) { session ->
                    val isExpanded = expandedSessionId == session.id
                    val durationMin = session.duration_seconds / 60
                    val durationSec = session.duration_seconds % 60
                    val formattedDuration = String.format("%02d:%02d min", durationMin, durationSec)
                    val formattedDate = formatDateTime(session.ended_at ?: session.started_at ?: session.created_at)

                    val exerciseCount = if (session.exercises.isNotEmpty()) {
                        session.exercises.size
                    } else if (session.total_exercises_completed > 0) {
                        session.total_exercises_completed
                    } else {
                        session.sets.map { it.exercise_name }.distinct().size
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                expandedSessionId = if (isExpanded) null else session.id
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = DarkSurface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isExpanded) KynectiaLime.copy(alpha = 0.5f) else DarkBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Miniatura de la rutina o portada
                                if (!session.cover_image_url.isNullOrBlank()) {
                                    AsyncImage(
                                        model = session.cover_image_url,
                                        contentDescription = session.routine_name,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(DarkSurfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.FitnessCenter,
                                            contentDescription = null,
                                            tint = KynectiaLime,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.routine_name,
                                        fontFamily = Exo2,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "$formattedDate • $formattedDuration",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = DarkSurfaceVariant
                                        ) {
                                            Text(
                                                text = "$exerciseCount ej.",
                                                fontSize = 10.sp,
                                                color = CianTech,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = DarkSurfaceVariant
                                        ) {
                                            Text(
                                                text = "${session.total_sets_completed.coerceAtLeast(session.sets.size)} series",
                                                fontSize = 10.sp,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (session.source == "tv" || session.source == "tv_standalone") {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = Color(0xFF10283E)
                                            ) {
                                                Text(
                                                    text = "📺 TV",
                                                    fontSize = 10.sp,
                                                    color = AzulElectrico,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF1E2810)
                                    ) {
                                        Text(
                                            text = "${session.total_volume_kg.toInt()} kg",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            fontWeight = FontWeight.Black,
                                            fontSize = 12.sp,
                                            color = KynectiaLime
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { sessionToDelete = session },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Borrar sesión",
                                            tint = TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Icon(
                                        if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Desglose de series y ejercicios cuando está expandido con imágenes
                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(14.dp))
                                HorizontalDivider(color = DarkBorder, thickness = 1.dp)
                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = "EJERCICIOS, SERIES E IMÁGENES:",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianTech,
                                    letterSpacing = 1.sp
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                val exerciseGroups = if (session.exercises.isNotEmpty()) {
                                    session.exercises
                                } else {
                                    session.sets.groupBy { it.exercise_name }.map { (name, setList) ->
                                        com.kynectia.app.data.model.WorkoutHistoryExerciseGroup(
                                            exerciseId = setList.firstOrNull()?.exercise_id,
                                            exerciseName = name,
                                            exerciseImageUrl = setList.firstOrNull()?.exercise_image_url,
                                            setsCount = setList.size,
                                            sets = setList
                                        )
                                    }
                                }

                                if (exerciseGroups.isEmpty()) {
                                    Text(
                                        text = "Sesión completada sin desglose detallado de series.",
                                        fontSize = 12.sp,
                                        color = TextMuted
                                    )
                                } else {
                                    exerciseGroups.forEach { exGroup ->
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = DarkSurfaceVariant.copy(alpha = 0.5f),
                                            border = androidx.compose.foundation.BorderStroke(0.5.dp, DarkBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Miniatura del ejercicio
                                                if (!exGroup.exerciseImageUrl.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = exGroup.exerciseImageUrl,
                                                        contentDescription = exGroup.exerciseName,
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(RoundedCornerShape(8.dp)),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(DarkSurface),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            Icons.Default.FitnessCenter,
                                                            contentDescription = null,
                                                            tint = TextMuted,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                }

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = exGroup.exerciseName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = Blanco
                                                    )
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        exGroup.sets.forEach { set ->
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = DarkSurface
                                                            ) {
                                                                Text(
                                                                    text = "S${set.set_number}: ${set.weight_kg.toInt()}kg × ${set.reps}",
                                                                    fontSize = 11.sp,
                                                                    color = KynectiaLime,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                                                    fontWeight = FontWeight.SemiBold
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
                }

                item {
                    Spacer(modifier = Modifier.height(40.dp))
                }
            }
        }
    }
}
