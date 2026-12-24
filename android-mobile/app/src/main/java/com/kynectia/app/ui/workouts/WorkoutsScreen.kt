package com.kynectia.app.ui.workouts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.WorkoutRoutine
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import com.kynectia.app.ui.common.SubscriptionPlanBadge
import com.kynectia.app.ui.common.UserAvatar
import com.kynectia.app.ui.tv.TvCastDialog
import com.kynectia.app.utils.VideoThumbnailManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutsScreen(
    viewModel: WorkoutsViewModel,
    onStartWorkout: (Int) -> Unit,
    onCreateRoutine: () -> Unit = {},
    onEditRoutine: (Int) -> Unit = {},
    onOpenHistoryAtDate: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val activeSession by viewModel.activeSession.collectAsState()
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val planFeatures = subscription.features
    var showTvCastDialog by remember { mutableStateOf(false) }
    var routineToDelete by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var blockedRoutineAttempt by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var pendingRoutineToStart by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var previewRoutine by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var planRestrictionMessage by remember { mutableStateOf<String?>(null) }
    var dismissedCyclicBanner by remember { mutableStateOf(false) }
    val repository = remember { TrainingRepository(context.applicationContext) }

    val customRoutinesCount = remember(state.routines) { state.routines.count { it.is_custom } }

    fun attemptCreateRoutine() {
        if (!planFeatures.allowCustomRoutines) {
            planRestrictionMessage = "Tu plan actual (${subscription.planName}) no incluye la creación de rutinas personalizadas."
            return
        }
        val maxCustom = planFeatures.maxCustomRoutines
        if (maxCustom != null && customRoutinesCount >= maxCustom) {
            planRestrictionMessage = "Has alcanzado el máximo de $maxCustom rutina(s) personalizada(s) permitidas en ${subscription.planName}."
            return
        }
        onCreateRoutine()
    }

    fun attemptStartRoutine(routine: WorkoutRoutine) {
        if (activeSession != null && activeSession?.routineId != routine.id) {
            blockedRoutineAttempt = routine
            return
        }
        // Si ya es la sesión en curso, reanudar directamente
        if (activeSession != null && activeSession?.routineId == routine.id) {
            onStartWorkout(routine.id)
            return
        }
        // Validar límite semanal de entrenamientos del plan
        val maxWeekly = planFeatures.maxWeeklyWorkouts
        if (maxWeekly != null && subscription.usage.weeklyWorkoutsUsed >= maxWeekly) {
            planRestrictionMessage = "Has alcanzado el límite semanal de $maxWeekly entrenamiento(s) de tu plan ${subscription.planName} (${subscription.usage.weeklyWorkoutsUsed}/$maxWeekly esta semana)."
            return
        }
        // Mostrar diálogo de confirmación antes de empezar
        pendingRoutineToStart = routine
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

    // Diálogo de vista previa de ejercicios al presionar la portada de una rutina
    if (previewRoutine != null) {
        RoutineExercisesPreviewDialog(
            routine = previewRoutine!!,
            repository = repository,
            onStartRoutine = { target ->
                previewRoutine = null
                attemptStartRoutine(target)
            },
            onDismiss = { previewRoutine = null }
        )
    }

    // Diálogo de confirmación antes de empezar un entrenamiento
    if (pendingRoutineToStart != null) {
        val targetRoutine = pendingRoutineToStart!!
        val weeklyLimit = planFeatures.maxWeeklyWorkouts
        AlertDialog(
            onDismissRequest = { pendingRoutineToStart = null },
            containerColor = DarkSurface,
            icon = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = CianTech, modifier = Modifier.size(30.dp)) },
            title = {
                Text(
                    text = "¿Iniciar entrenamiento?",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Vas a comenzar la rutina \"${targetRoutine.name}\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "• ${targetRoutine.exercises.size} ejercicio(s)  •  ${targetRoutine.estimated_duration_minutes} min aprox.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (weeklyLimit != null) {
                        Text(
                            text = "Sesiones registradas esta semana: ${subscription.usage.weeklyWorkoutsUsed} / $weeklyLimit",
                            style = MaterialTheme.typography.bodySmall,
                            color = CianTech,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idToStart = targetRoutine.id
                        pendingRoutineToStart = null
                        onStartWorkout(idToStart)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Comenzar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRoutineToStart = null }) {
                    Text("Cancelar", color = TextSecondary)
                }
            }
        )
    }

    // Diálogo cuando una característica o límite está restringido por el plan
    if (planRestrictionMessage != null) {
        AlertDialog(
            onDismissRequest = { planRestrictionMessage = null },
            containerColor = DarkSurface,
            icon = { Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(30.dp)) },
            title = {
                Text(
                    text = "Límite de tu plan (${subscription.planName})",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = planRestrictionMessage!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { planRestrictionMessage = null },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Diálogo para iniciar sesión / vincular cuenta en TV
    if (showTvCastDialog) {
        TvCastDialog(
            athleteName = resolvedAthleteName,
            onDismissRequest = { showTvCastDialog = false }
        )
    }

    // Diálogo de confirmación para eliminar rutina personalizada
    if (routineToDelete != null) {
        AlertDialog(
            onDismissRequest = { routineToDelete = null },
            containerColor = DarkSurface,
            title = {
                Text(
                    text = "¿Eliminar rutina?",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = "¿Estás seguro de que deseas eliminar permanentemente la rutina '${routineToDelete?.name}'?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        routineToDelete?.let { viewModel.deleteRoutine(it.id) }
                        routineToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaOrange, contentColor = Blanco)
                ) {
                    Text("Eliminar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { routineToDelete = null }) {
                    Text("Cancelar", color = TextSecondary)
                }
            }
        )
    }

    // Diálogo de bloqueo cuando se intenta iniciar otra rutina mientras hay una sesión activa
    if (blockedRoutineAttempt != null) {
        AlertDialog(
            onDismissRequest = { blockedRoutineAttempt = null },
            containerColor = DarkSurface,
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = KynectiaOrange) },
            title = {
                Text(
                    text = "Entrenamiento en curso",
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = "Ya tienes una sesión de entrenamiento activa ('${activeSession?.routineName}').\n\nMientras esta sesión esté en curso, no puedes iniciar otra rutina. Debes reanudarla o finalizarla/descartarla para comenzar una nueva.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val activeId = activeSession?.routineId
                        blockedRoutineAttempt = null
                        if (activeId != null) onStartWorkout(activeId)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Color(0xFF0D1117))
                ) {
                    Text("Reanudar Sesión", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val nextToStart = blockedRoutineAttempt
                        viewModel.cancelActiveSession()
                        blockedRoutineAttempt = null
                        if (nextToStart != null) onStartWorkout(nextToStart.id)
                    }
                ) {
                    Text("Descartar y Cambiar", color = KynectiaOrange)
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                expandedHeight = 52.dp,
                title = {
                    KynectiaBrandLogo(
                        size = 32.dp,
                        showText = true,
                        showTagline = true,
                        horizontal = true
                    )
                },
                actions = {
                    SubscriptionPlanBadge(
                        modifier = Modifier.padding(end = 2.dp),
                        subscription = subscription
                    )
                    if (isTvConnected) {
                        IconButton(onClick = { TvCastManager.rotateTvScreen(context) }) {
                            Icon(
                                Icons.Default.ScreenRotation,
                                contentDescription = "Girar Pantalla TV",
                                tint = CianTech
                            )
                        }
                    }

                    IconButton(onClick = {
                        if (!planFeatures.allowTvMonitor) {
                            planRestrictionMessage = "El Modo Monitor en Android TV no está habilitado en tu plan actual (${subscription.planName})."
                        } else {
                            showTvCastDialog = true
                        }
                    }) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Tv,
                                contentDescription = "Transmitir a TV",
                                tint = if (isTvConnected) CianTech else TextSecondary
                            )
                            if (isTvConnected) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(CianTech)
                                        .align(Alignment.TopEnd)
                                )
                            }
                        }
                    }

                    IconButton(onClick = { viewModel.loadRoutines() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Recargar", tint = TextPrimary)
                    }

                    val currentProfile = remember(subscription) {
                        com.kynectia.app.data.api.SessionManager.getInstance(context).getUserProfile()
                    }
                    UserAvatar(
                        avatarUrl = currentProfile.avatarUrl,
                        fullName = currentProfile.fullName,
                        size = 28.dp,
                        borderWidth = 1.5.dp,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { attemptCreateRoutine() },
                containerColor = KynectiaLime,
                contentColor = Blanco,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = {
                    Text(
                        text = "CREAR RUTINA",
                        fontFamily = Exo2,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp,
                        letterSpacing = 0.5.sp
                    )
                }
            )
        },
        containerColor = DarkBackground
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Banner de Sesión de Entrenamiento Activa
            if (activeSession != null) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onStartWorkout(activeSession!!.routineId) },
                        color = Color(0xFF132210),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, KynectiaLime)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(KynectiaLime)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (activeSession!!.source.equals("tv", ignoreCase = true)) {
                                        "ENTRENAMIENTO EN CURSO • EN TV"
                                    } else {
                                        "ENTRENAMIENTO EN CURSO"
                                    },
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 11.sp,
                                    color = KynectiaLime,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = activeSession!!.routineName,
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Blanco
                                )
                            }
                            Button(
                                onClick = { onStartWorkout(activeSession!!.routineId) },
                                colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Color(0xFF0D1117)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("REANUDAR", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Banner de sugerencia automática de Rutinas Cíclicas al abrir la app
            val suggestedRoutine = state.suggestedNextRoutine
            if (state.cyclicRoutinesEnabled && suggestedRoutine != null && !dismissedCyclicBanner && activeSession == null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = HighlightCardBg,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, CianTech.copy(alpha = 0.7f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Autorenew,
                                        contentDescription = null,
                                        tint = CianTech,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "RUTINA CÍCLICA SUGERIDA (#${state.suggestedNextPosition ?: 1})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                        color = CianTech,
                                        letterSpacing = 0.7.sp
                                    )
                                }
                                IconButton(
                                    onClick = { dismissedCyclicBanner = true },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Ocultar sugerencia",
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = suggestedRoutine.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                            Text(
                                text = if (!state.lastCompletedRoutineName.isNullOrBlank()) {
                                    "Última registrada: ${state.lastCompletedRoutineName} • Toca continuar con esta rutina."
                                } else {
                                    "Primera rutina en tu orden de Mis Rutinas."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { attemptStartRoutine(suggestedRoutine) },
                                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Iniciar ahora", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.onShowOnlyCustomSelected() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.5f))
                                ) {
                                    Text("Ver orden", color = CianTech, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                            val lastDateLabel = state.lastCompletedDate?.let { iso ->
                                val parts = iso.split("-")
                                if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
                            }
                            OutlinedButton(
                                onClick = { onOpenHistoryAtDate(state.lastCompletedDate) },
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.DateRange, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (!lastDateLabel.isNullOrBlank()) {
                                        "Ver historial del último entreno ($lastDateLabel)"
                                    } else {
                                        "Ver historial del último entrenamiento"
                                    },
                                    color = CianTech,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            // Buscador
            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                    placeholder = { Text("Buscar rutina o músculo...", color = TextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Limpiar", tint = TextSecondary)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = KynectiaLime,
                        unfocusedBorderColor = DarkBorder,
                        focusedContainerColor = DarkSurface,
                        unfocusedContainerColor = DarkSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    singleLine = true
                )
            }

            // Chips de filtro: Todas, Mis Rutinas, Dificultades
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Todas
                    item {
                        val isAllSelected = !state.showOnlyCustom && state.selectedDifficulty == null
                        FilterChip(
                            selected = isAllSelected,
                            onClick = { viewModel.onShowAllSelected() },
                            label = { Text("Todas") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Blanco,
                                containerColor = DarkSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isAllSelected,
                                borderColor = DarkBorder,
                                selectedBorderColor = KynectiaLime
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    // Mis Rutinas (Personalizadas)
                    item {
                        FilterChip(
                            selected = state.showOnlyCustom,
                            onClick = { viewModel.onShowOnlyCustomSelected() },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        if (state.customCount > 0) "Mis Rutinas (${state.customCount})" else "Mis Rutinas"
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CianTech,
                                selectedLabelColor = if (ThemeManager.isDarkTheme) Color(0xFF08142C) else Blanco,
                                containerColor = DarkSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.showOnlyCustom,
                                borderColor = DarkBorder,
                                selectedBorderColor = CianTech
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    // Dificultades
                    val difficulties = listOf(
                        "Principiante" to "beginner",
                        "Intermedio" to "intermediate",
                        "Avanzado" to "advanced"
                    )
                    items(difficulties) { (label, value) ->
                        val isSelected = !state.showOnlyCustom && state.selectedDifficulty == value
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.onDifficultySelected(value) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Blanco,
                                containerColor = DarkSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = DarkBorder,
                                selectedBorderColor = KynectiaLime
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            }

            // Estado de carga o lista vacía
            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = KynectiaLime)
                    }
                }
            } else if (state.routines.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = if (state.showOnlyCustom) CianTech else KynectiaLime,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = if (state.showOnlyCustom) "Aún no tienes rutinas personalizadas" else "No se encontraron rutinas",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (state.showOnlyCustom)
                                    "Crea tu primera rutina a medida seleccionando ejercicios, series, repeticiones, descansos y pesos."
                                else
                                    "Intenta cambiar los filtros de búsqueda o dificultad.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            if (state.showOnlyCustom) {
                                Spacer(modifier = Modifier.height(18.dp))
                                Button(
                                    onClick = { attemptCreateRoutine() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CianTech,
                                        contentColor = Color(0xFF0D1117)
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Crear Mi Rutina", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                items(state.routines) { routine ->
                    val inMyRoutines = state.myRoutineIds.contains(routine.id) || state.baseRoutineIds.contains(routine.id)
                    val myIdx = state.myRoutineIds.indexOf(routine.id)
                    val showOrderControls = state.showOnlyCustom && myIdx >= 0
                    val isEditableInMyRoutines = state.showOnlyCustom || routine.is_custom
                    WorkoutRoutineCard(
                        routine = routine,
                        isInMyRoutines = inMyRoutines,
                        cyclePosition = if (showOrderControls) myIdx + 1 else null,
                        canMoveUp = showOrderControls && myIdx > 0,
                        canMoveDown = showOrderControls && myIdx < state.myRoutineIds.lastIndex,
                        onStartClick = { attemptStartRoutine(routine) },
                        onCoverClick = { previewRoutine = routine },
                        onToggleMyRoutines = if (routine.owner_user_id == null && !routine.is_custom) {
                            { viewModel.toggleRoutineInMyRoutines(routine.id) }
                        } else if (state.showOnlyCustom && routine.owner_user_id != null) {
                            { viewModel.toggleRoutineInMyRoutines(routine.id) }
                        } else null,
                        onMoveUp = if (showOrderControls) {
                            { viewModel.moveMyRoutine(routine.id, -1) }
                        } else null,
                        onMoveDown = if (showOrderControls) {
                            { viewModel.moveMyRoutine(routine.id, 1) }
                        } else null,
                        onEditClick = if (isEditableInMyRoutines) { { onEditRoutine(routine.id) } } else null,
                        onDeleteClick = if (routine.is_custom && routine.owner_user_id == null) { { routineToDelete = routine } } else null
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun WorkoutRoutineCard(
    routine: WorkoutRoutine,
    isInMyRoutines: Boolean = false,
    cyclePosition: Int? = null,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onStartClick: () -> Unit,
    onCoverClick: () -> Unit = onStartClick,
    onToggleMyRoutines: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    onDuplicateClick: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onStartClick() },
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            // Portada con gradiente (pulsar abre vista previa completa de ejercicios)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clickable { onCoverClick() }
            ) {
                val resolvedCover = ApiClient.resolveMediaUrl(LocalContext.current, routine.cover_image_url)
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
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF1E293B), DarkSurface)
                                )
                            )
                    )
                }

                // Overlay oscuro para legibilidad
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC0D1117))
                            )
                        )
                )

                // Badges en la parte superior
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Badge si es Rutina Personalizada
                    if (routine.is_custom) {
                        Surface(
                            color = CianTech,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = Color(0xFF0D1117),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "PERSONALIZADA",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF0D1117)
                                )
                            }
                        }
                    } else {
                        Surface(
                            color = DarkBackground.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = routine.category,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }

                    // Badge de Dificultad
                    Surface(
                        color = when (routine.difficulty_level.lowercase()) {
                            "advanced" -> KynectiaOrange
                            "intermediate" -> Color(0xFFF59E0B)
                            else -> SuccessGreen
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = routine.difficulty_level.uppercase(),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                // Indicador discreto para ver ejercicios al tocar la portada
                Surface(
                    color = Color(0xAA0D1117),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = "Ver ejercicios de la rutina",
                            tint = CianTech,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Ver ejercicios",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // Información de la rutina
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = routine.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )

                        if (!routine.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = routine.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2
                            )
                        }
                    }

                    // Acciones de orden (#1..N), Mis Rutinas y Editar/Eliminar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (cyclePosition != null) {
                            Surface(
                                color = CianTech.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "#$cyclePosition",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianTech,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMoveUp?.invoke() },
                                enabled = canMoveUp,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Subir en Mis Rutinas",
                                    tint = if (canMoveUp) CianTech else TextMuted.copy(alpha = 0.35f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMoveDown?.invoke() },
                                enabled = canMoveDown,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Bajar en Mis Rutinas",
                                    tint = if (canMoveDown) CianTech else TextMuted.copy(alpha = 0.35f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (onToggleMyRoutines != null) {
                            Surface(
                                onClick = onToggleMyRoutines,
                                shape = RoundedCornerShape(999.dp),
                                color = if (isInMyRoutines) SuccessGreen.copy(alpha = 0.16f) else DarkSurfaceVariant,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isInMyRoutines) SuccessGreen else DarkBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isInMyRoutines) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                                        contentDescription = if (isInMyRoutines) "En Mis Rutinas" else "Agregar a Mis Rutinas",
                                        tint = if (isInMyRoutines) SuccessGreen else CianTech,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isInMyRoutines) "En Mis Rutinas" else "+ Mis Rutinas",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isInMyRoutines) SuccessGreen else TextPrimary
                                    )
                                }
                            }
                        }

                        if (onEditClick != null) {
                            IconButton(
                                onClick = onEditClick,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Editar rutina",
                                    tint = CianTech,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (onDeleteClick != null) {
                            IconButton(
                                onClick = onDeleteClick,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Eliminar rutina",
                                    tint = KynectiaOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Timer,
                                contentDescription = null,
                                tint = KynectiaLime,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${routine.estimated_duration_minutes} min",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = KynectiaLime,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${routine.exercises.size} ejercicios",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Button(
                        onClick = onStartClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AzulElectrico,
                            contentColor = Blanco
                        ),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "ENTRENAR",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutineExercisesPreviewDialog(
    routine: WorkoutRoutine,
    repository: TrainingRepository,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detailedRoutine by remember(routine.id) { mutableStateOf(routine) }
    var isLoadingDetail by remember(routine.id) { mutableStateOf(routine.exercises.isEmpty()) }
    var selectedExerciseDetail by remember { mutableStateOf<com.kynectia.app.data.model.Exercise?>(null) }

    LaunchedEffect(routine.id) {
        try {
            val fresh = repository.getWorkoutDetail(routine.id)
            if (fresh != null) {
                detailedRoutine = fresh
            }
        } finally {
            isLoadingDetail = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // PORTADA SUPERIOR
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                ) {
                    val resolvedCover = ApiClient.resolveMediaUrl(context, detailedRoutine.cover_image_url)
                    if (!resolvedCover.isNullOrBlank()) {
                        AsyncImage(
                            model = resolvedCover,
                            contentDescription = detailedRoutine.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF17253D), DarkSurface)
                                    )
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x55060C16), Color(0xEA0D1420))
                                )
                            )
                    )

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .background(Color(0x99060C16), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cerrar",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = CianTech.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = detailedRoutine.category.uppercase(),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CianTech,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                color = when (detailedRoutine.difficulty_level.lowercase()) {
                                    "advanced" -> KynectiaOrange
                                    "intermediate" -> Color(0xFFF59E0B)
                                    else -> SuccessGreen
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = when (detailedRoutine.difficulty_level.lowercase()) {
                                        "beginner" -> "PRINCIPIANTE"
                                        "intermediate" -> "INTERMEDIO"
                                        "advanced" -> "AVANZADO"
                                        else -> detailedRoutine.difficulty_level.uppercase()
                                    },
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "${detailedRoutine.estimated_duration_minutes} min • ${detailedRoutine.exercises.size} ej.",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFD5E1F2)
                            )
                        }
                        Text(
                            text = detailedRoutine.name,
                            fontFamily = Exo2,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!detailedRoutine.description.isNullOrBlank()) {
                            Text(
                                text = detailedRoutine.description!!,
                                fontSize = 11.5.sp,
                                color = Color(0xFFD5E1F2),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
                        text = "EJERCICIOS DE LA RUTINA (${detailedRoutine.exercises.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = CianTech,
                        letterSpacing = 0.8.sp
                    )

                    when {
                        isLoadingDetail -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = CianTech)
                            }
                        }

                        detailedRoutine.exercises.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Esta rutina aún no tiene ejercicios asignados.",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(detailedRoutine.exercises) { idx, ex ->
                                    val thumbModel = VideoThumbnailManager.resolveEffectiveImageUrl(
                                        context = context,
                                        exerciseId = ex.exercise_id,
                                        demoImageUrl = ex.demo_image_url
                                    )
                                    LaunchedEffect(ex.exercise_id, ex.demo_image_url, ex.demo_video_url) {
                                        if (ex.demo_image_url.isNullOrBlank() && !ex.demo_video_url.isNullOrBlank()) {
                                            VideoThumbnailManager.ensureThumbnailFromVideo(
                                                context = context,
                                                exerciseId = ex.exercise_id,
                                                demoImageUrl = ex.demo_image_url,
                                                demoVideoUrl = ex.demo_video_url
                                            )
                                        }
                                    }

                                    val setsRepsLabel = if ((ex.duration_seconds ?: 0) > 0 && ex.reps == 0) {
                                        "${ex.sets} series × ${ex.duration_seconds} s"
                                    } else {
                                        "${ex.sets} series × ${ex.reps} reps"
                                    }
                                    val restLabel = "${ex.rest_seconds} s desc."
                                    val weightLabel = ex.recommended_weight_kg
                                        ?.takeIf { it > 0.0 }
                                        ?.let { w ->
                                            val formatted = if (w % 1.0 == 0.0) w.toInt().toString() else w.toString()
                                            "$formatted kg"
                                        } ?: "Autocarga"

                                    Surface(
                                        onClick = {
                                            scope.launch {
                                                val fallback = com.kynectia.app.data.model.Exercise(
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
                                                val fullMatch = try {
                                                    val catalog = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                        repository.getExercises()
                                                    }
                                                    catalog.find { it.id == ex.exercise_id }
                                                        ?: catalog.find { it.name.equals(ex.exercise_name ?: "", ignoreCase = true) }
                                                } catch (_: Exception) {
                                                    null
                                                }
                                                selectedExerciseDetail = fullMatch ?: fallback
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = DarkSurfaceVariant,
                                        border = BorderStroke(1.dp, DarkBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            // Imagen miniatura
                                            if (!thumbModel.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = thumbModel,
                                                    contentDescription = ex.exercise_name ?: "Ejercicio",
                                                    modifier = Modifier
                                                        .size(66.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .border(1.dp, DarkBorder, RoundedCornerShape(10.dp)),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .size(66.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(CianTech.copy(alpha = 0.14f))
                                                        .border(1.dp, CianTech.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "#${idx + 1}",
                                                        fontWeight = FontWeight.Black,
                                                        color = CianTech,
                                                        fontSize = 16.sp
                                                    )
                                                }
                                            }

                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Text(
                                                    text = "${idx + 1}. ${ex.exercise_name ?: "Ejercicio"}",
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TextPrimary,
                                                    maxLines = 2,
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

                                                // Series, descanso y peso
                                                LazyRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    item {
                                                        PreviewExerciseMetricPill(
                                                            icon = Icons.Default.Repeat,
                                                            text = setsRepsLabel,
                                                            color = KynectiaLime
                                                        )
                                                    }
                                                    item {
                                                        PreviewExerciseMetricPill(
                                                            icon = Icons.Default.Timer,
                                                            text = restLabel,
                                                            color = CianTech
                                                        )
                                                    }
                                                    item {
                                                        PreviewExerciseMetricPill(
                                                            icon = Icons.Default.FitnessCenter,
                                                            text = weightLabel,
                                                            color = Color(0xFFF59E0B)
                                                        )
                                                    }
                                                }

                                                // Implementos
                                                if (ex.equipment_names.isNotEmpty()) {
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        items(ex.equipment_names) { eq ->
                                                            Surface(
                                                                onClick = { com.kynectia.app.ui.common.CatalogInfoController.openEquipment(eq) },
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = CianTech.copy(alpha = 0.12f),
                                                                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
                                                            ) {
                                                                Text(
                                                                    text = eq,
                                                                    fontSize = 9.5.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = TextPrimary,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                    maxLines = 1,
                                                                    softWrap = false
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                // Indicaciones específicas
                                                if (!ex.specific_instructions.isNullOrBlank()) {
                                                    Text(
                                                        text = ex.specific_instructions,
                                                        fontSize = 11.sp,
                                                        color = TextSecondary,
                                                        maxLines = 3,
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

                // BARRA INFERIOR FIJA
                HorizontalDivider(color = DarkBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkBackground.copy(alpha = 0.6f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.weight(0.9f)
                    ) {
                        Text("Cerrar", color = TextPrimary, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onStartRoutine(detailedRoutine) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AzulElectrico,
                            contentColor = Blanco
                        ),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "INICIAR RUTINA",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }

    selectedExerciseDetail?.let { exDetail ->
        com.kynectia.app.ui.exercises.ExerciseDetailDialog(
            exercise = exDetail,
            onDismiss = { selectedExerciseDetail = null }
        )
    }
}

@Composable
private fun PreviewExerciseMetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
