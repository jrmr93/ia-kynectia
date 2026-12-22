package com.kynectia.app.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.WorkoutHistoryItem
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import com.kynectia.app.ui.common.SubscriptionPlanBadge
import com.kynectia.app.utils.VideoThumbnailManager
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SPANISH_MONTHS = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
)
private val SPANISH_WEEKDAYS_SHORT = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

private fun parseSessionLocalDate(session: WorkoutHistoryItem): LocalDate? {
    val raw = session.started_at ?: session.ended_at ?: session.created_at ?: return null
    return try {
        Instant.parse(raw).atZone(ZoneId.systemDefault()).toLocalDate()
    } catch (_: Exception) {
        try {
            LocalDate.parse(raw.take(10))
        } catch (_: Exception) {
            null
        }
    }
}

private fun parseSessionInstantMillis(session: WorkoutHistoryItem): Long {
    val raw = session.ended_at ?: session.started_at ?: session.created_at ?: return session.id.toLong()
    return try {
        Instant.parse(raw).toEpochMilli()
    } catch (_: Exception) {
        session.id.toLong()
    }
}

private fun formatLocalDateReadable(date: LocalDate): String {
    val monthName = SPANISH_MONTHS.getOrElse(date.monthValue - 1) { "" }
    return "${date.dayOfMonth} de $monthName de ${date.year}"
}

private fun formatDateTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "Reciente"
    return try {
        val dt = Instant.parse(raw).atZone(ZoneId.systemDefault())
        dt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
    } catch (_: Exception) {
        val clean = raw.replace("T", " ").substringBefore(".")
        if (clean.length >= 16) clean.substring(0, 16) else clean
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WorkoutHistoryScreen(
    repository: TrainingRepository,
    initialDateIso: String? = null,
    jumpToLatestIfNoDate: Boolean = false,
    onInitialDateConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var historyItems by remember { mutableStateOf<List<WorkoutHistoryItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var expandedSessionId by remember { mutableStateOf<Int?>(null) }
    var sessionToDelete by remember { mutableStateOf<WorkoutHistoryItem?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedSessionIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    // Estado del calendario gráfico
    val parsedInitialDate = remember(initialDateIso) {
        initialDateIso?.take(10)?.let {
            try { LocalDate.parse(it) } catch (_: Exception) { null }
        }
    }
    var displayedMonth by remember { mutableStateOf(parsedInitialDate?.let { YearMonth.from(it) } ?: YearMonth.now()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(parsedInitialDate) }
    var isCalendarExpanded by remember { mutableStateOf(true) }
    var didApplyInitialDate by remember { mutableStateOf(false) }

    LaunchedEffect(parsedInitialDate) {
        if (parsedInitialDate != null) {
            selectedDate = parsedInitialDate
            displayedMonth = YearMonth.from(parsedInitialDate)
            isCalendarExpanded = true
            didApplyInitialDate = true
            onInitialDateConsumed()
        }
    }

    LaunchedEffect(historyItems, jumpToLatestIfNoDate, didApplyInitialDate) {
        if (jumpToLatestIfNoDate && !didApplyInitialDate && historyItems.isNotEmpty()) {
            val latestDate = historyItems
                .sortedWith(compareByDescending<WorkoutHistoryItem> { parseSessionInstantMillis(it) }.thenByDescending { it.id })
                .firstNotNullOfOrNull { parseSessionLocalDate(it) }
            if (latestDate != null) {
                selectedDate = latestDate
                displayedMonth = YearMonth.from(latestDate)
                isCalendarExpanded = true
            }
            didApplyInitialDate = true
            onInitialDateConsumed()
        }
    }

    val workoutsCountByDate = remember(historyItems) {
        val counts = mutableMapOf<LocalDate, Int>()
        historyItems.forEach { item ->
            val d = parseSessionLocalDate(item)
            if (d != null) {
                counts[d] = (counts[d] ?: 0) + 1
            }
        }
        counts
    }

    // Numeración cronológica por día (1..N dentro de cada fecha) y orden del más reciente al más antiguo
    val dailyOrderById = remember(historyItems) {
        val map = mutableMapOf<Int, Pair<Int, Int>>() // sessionId -> (numeroDelDia, totalDelDia)
        historyItems
            .groupBy { parseSessionLocalDate(it) }
            .forEach { (_, daySessions) ->
                val chronological = daySessions.sortedWith(
                    compareBy<WorkoutHistoryItem> { parseSessionInstantMillis(it) }.thenBy { it.id }
                )
                val total = chronological.size
                chronological.forEachIndexed { idx, s ->
                    map[s.id] = (idx + 1) to total
                }
            }
        map
    }

    val filteredHistory = remember(historyItems, selectedDate) {
        val base = if (selectedDate == null) {
            historyItems
        } else {
            historyItems.filter { parseSessionLocalDate(it) == selectedDate }
        }
        base.sortedWith(
            compareByDescending<WorkoutHistoryItem> { parseSessionInstantMillis(it) }.thenByDescending { it.id }
        )
    }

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

    if (showBulkDeleteDialog && selectedSessionIds.isNotEmpty()) {
        val countToDelete = selectedSessionIds.size
        AlertDialog(
            onDismissRequest = { if (!isDeleting) showBulkDeleteDialog = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed) },
            title = {
                Text(
                    "¿Eliminar $countToDelete ${if (countToDelete == 1) "sesión" else "sesiones"}?",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Se eliminarán permanentemente $countToDelete ${if (countToDelete == 1) "registro seleccionado" else "registros seleccionados"} de tu historial. Esta acción no se puede deshacer.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idsToRemove = selectedSessionIds.toList()
                        isDeleting = true
                        coroutineScope.launch {
                            try {
                                val deletedIds = mutableSetOf<Int>()
                                for (id in idsToRemove) {
                                    if (repository.deleteWorkoutSession(id)) {
                                        deletedIds.add(id)
                                    }
                                }
                                if (deletedIds.isNotEmpty()) {
                                    historyItems = historyItems.filter { it.id !in deletedIds }
                                }
                            } finally {
                                isDeleting = false
                                showBulkDeleteDialog = false
                                selectedSessionIds = emptySet()
                                isSelectionMode = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Blanco),
                    enabled = !isDeleting
                ) {
                    Text(if (isDeleting) "Borrando..." else "Eliminar ($countToDelete)")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBulkDeleteDialog = false },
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
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val context = LocalContext.current

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                expandedHeight = 52.dp,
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
        if (!subscription.features.allowWorkoutHistory) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = DarkSurface,
                    border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = CalorieOrange, modifier = Modifier.size(44.dp))
                        Text(
                            text = "Historial restringido en ${subscription.planName}",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Tu plan actual no incluye el acceso al historial y calendario de sesiones. Actualiza tu suscripción para consultarlo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else if (isLoading) {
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
            val totalWorkouts = filteredHistory.size
            val totalVolume = filteredHistory.sumOf { it.total_volume_kg }
            val totalSets = filteredHistory.sumOf { it.total_sets_completed }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Control Gráfico de Calendario para Buscar Entrenamientos
                item {
                    MobileHistoryCalendarCard(
                        displayedMonth = displayedMonth,
                        selectedDate = selectedDate,
                        workoutsCountByDate = workoutsCountByDate,
                        isExpanded = isCalendarExpanded,
                        onToggleExpand = { isCalendarExpanded = !isCalendarExpanded },
                        onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                        onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                        onSelectDate = { clickedDate ->
                            selectedDate = if (selectedDate == clickedDate) null else clickedDate
                        },
                        onJumpToday = {
                            val today = LocalDate.now()
                            displayedMonth = YearMonth.from(today)
                            selectedDate = today
                        },
                        onClearDate = { selectedDate = null }
                    )
                }

                // Tarjeta de Resumen de Progreso (Global o de la fecha seleccionada)
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = DarkSurface,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = if (selectedDate != null) {
                                    "RESUMEN DEL ${formatLocalDateReadable(selectedDate!!).uppercase()}"
                                } else {
                                    "RESUMEN DE PROGRESO"
                                },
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSelectionMode) {
                                "${selectedSessionIds.size} ${if (selectedSessionIds.size == 1) "SELECCIONADA" else "SELECCIONADAS"}"
                            } else if (selectedDate != null) {
                                "SESIONES DEL DÍA ($totalWorkouts)"
                            } else {
                                "HISTORIAL DE SESIONES ($totalWorkouts)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelectionMode) CianTech else TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (!isSelectionMode) {
                                if (selectedDate != null) {
                                    TextButton(
                                        onClick = { selectedDate = null },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text("Ver todas", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (filteredHistory.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            isSelectionMode = true
                                            selectedSessionIds = emptySet()
                                            expandedSessionId = null
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CheckBox,
                                            contentDescription = null,
                                            tint = CianTech,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Seleccionar", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                val visibleIds = filteredHistory.map { it.id }.toSet()
                                val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedSessionIds }
                                TextButton(
                                    onClick = {
                                        selectedSessionIds = if (allVisibleSelected) {
                                            selectedSessionIds - visibleIds
                                        } else {
                                            selectedSessionIds + visibleIds
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        if (allVisibleSelected) "Ninguna" else "Todas",
                                        color = CianTech,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        isSelectionMode = false
                                        selectedSessionIds = emptySet()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    if (isSelectionMode) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = { showBulkDeleteDialog = true },
                            enabled = selectedSessionIds.isNotEmpty() && !isDeleting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ErrorRed,
                                contentColor = Blanco,
                                disabledContainerColor = DarkSurfaceVariant,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (selectedSessionIds.isEmpty()) {
                                    "Selecciona sesiones para eliminar"
                                } else {
                                    "Eliminar seleccionadas (${selectedSessionIds.size})"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                if (filteredHistory.isEmpty() && selectedDate != null) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = DarkSurface,
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.EventBusy,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Sin entrenamientos registrados el ${formatLocalDateReadable(selectedDate!!)}",
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { selectedDate = null },
                                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
                                ) {
                                    Text("Ver todos los entrenamientos", color = CianTech, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                items(filteredHistory, key = { it.id }) { session ->
                    val isSelected = session.id in selectedSessionIds
                    val isExpanded = !isSelectionMode && expandedSessionId == session.id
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
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedSessionIds = if (isSelected) {
                                            selectedSessionIds - session.id
                                        } else {
                                            selectedSessionIds + session.id
                                        }
                                    } else {
                                        expandedSessionId = if (isExpanded) null else session.id
                                    }
                                },
                                onLongClick = {
                                    if (!isSelectionMode) {
                                        isSelectionMode = true
                                        expandedSessionId = null
                                        selectedSessionIds = setOf(session.id)
                                    }
                                }
                            ),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) ErrorRed.copy(alpha = 0.12f) else DarkSurface,
                        border = androidx.compose.foundation.BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            when {
                                isSelected -> ErrorRed.copy(alpha = 0.8f)
                                isExpanded -> KynectiaLime.copy(alpha = 0.5f)
                                else -> DarkBorder
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSelectionMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedSessionIds = if (checked) {
                                                selectedSessionIds + session.id
                                            } else {
                                                selectedSessionIds - session.id
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = ErrorRed,
                                            uncheckedColor = TextSecondary,
                                            checkmarkColor = Blanco
                                        ),
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                }
                                // Miniatura de la rutina o portada
                                val resolvedCover = ApiClient.resolveMediaUrl(LocalContext.current, session.cover_image_url)
                                if (!resolvedCover.isNullOrBlank()) {
                                    AsyncImage(
                                        model = resolvedCover,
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
                                    val dayOrder = dailyOrderById[session.id]
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (dayOrder != null) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = AzulElectrico.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, AzulElectrico.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "#${dayOrder.first}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = AzulElectrico,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = session.routine_name,
                                            fontFamily = Exo2,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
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
                                        color = AzulElectrico.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "${session.total_volume_kg.toInt()} kg",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            fontWeight = FontWeight.Black,
                                            fontSize = 12.sp,
                                            color = KynectiaLime
                                        )
                                    }
                                    if (!isSelectionMode) {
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
                                                val ctx = LocalContext.current
                                                val resolvedHistoryExImage = exGroup.exerciseImageUrl?.takeIf { it.isNotBlank() }
                                                    ?.let { ApiClient.resolveMediaUrl(ctx, it) }
                                                    ?: exGroup.exerciseId?.let { exId ->
                                                        VideoThumbnailManager.resolveEffectiveImageUrl(ctx, exId, null)
                                                    }
                                                if (!resolvedHistoryExImage.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = resolvedHistoryExImage,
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


@Composable
private fun MobileHistoryCalendarCard(
    displayedMonth: YearMonth,
    selectedDate: LocalDate?,
    workoutsCountByDate: Map<LocalDate, Int>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToday: () -> Unit,
    onClearDate: () -> Unit
) {
    val today = remember { LocalDate.now() }
    val monthName = SPANISH_MONTHS.getOrElse(displayedMonth.monthValue - 1) { "" }
    val firstDayOfMonth = displayedMonth.atDay(1)
    // DayOfWeek.MONDAY = 1 .. SUNDAY = 7 -> offset 0..6
    val startOffset = firstDayOfMonth.dayOfWeek.value - 1
    val daysInMonth = displayedMonth.lengthOfMonth()
    val cells = remember(displayedMonth) {
        buildList<LocalDate?> {
            repeat(startOffset) { add(null) }
            for (d in 1..daysInMonth) {
                add(displayedMonth.atDay(d))
            }
            while (size % 7 != 0) add(null)
        }
    }
    val activeDaysInMonth = remember(displayedMonth, workoutsCountByDate) {
        workoutsCountByDate.keys.count { YearMonth.from(it) == displayedMonth }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, if (selectedDate != null) CianTech.copy(alpha = 0.5f) else DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Cabecera del Calendario
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleExpand() }
                        .padding(vertical = 2.dp, horizontal = 4.dp)
                ) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = CianTech,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "CALENDARIO DE ENTRENAMIENTOS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = if (selectedDate != null) {
                                "Filtro: ${formatLocalDateReadable(selectedDate)}"
                            } else {
                                "$activeDaysInMonth ${if (activeDaysInMonth == 1) "día activo" else "días activos"} en $monthName"
                            },
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Contraer calendario" else "Expandir calendario",
                        tint = TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    // Controles de navegación de mes + botones Hoy / Todas
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onPrevMonth,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkSurfaceVariant)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Mes anterior", tint = TextPrimary)
                            }
                            Text(
                                text = "$monthName ${displayedMonth.year}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            IconButton(
                                onClick = onNextMonth,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkSurfaceVariant)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Mes siguiente", tint = TextPrimary)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = DarkSurfaceVariant,
                                border = BorderStroke(1.dp, DarkBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onJumpToday() }
                            ) {
                                Text(
                                    text = "Hoy",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = KynectiaLime,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            if (selectedDate != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = CianTech.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onClearDate() }
                                ) {
                                    Text(
                                        text = "Todas",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CianTech,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Días de la semana
                    Row(modifier = Modifier.fillMaxWidth()) {
                        SPANISH_WEEKDAYS_SHORT.forEach { dayLabel ->
                            Text(
                                text = dayLabel,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Cuadrícula de semanas (6 filas máx)
                    cells.chunked(7).forEach { week ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            week.forEach { dayDate ->
                                if (dayDate == null) {
                                    Spacer(modifier = Modifier.weight(1f).height(42.dp))
                                } else {
                                    val count = workoutsCountByDate[dayDate] ?: 0
                                    val isSelected = selectedDate == dayDate
                                    val isToday = today == dayDate

                                    val bgColor = when {
                                        isSelected -> AzulElectrico
                                        count > 0 -> CalendarActiveDayBg
                                        else -> Color.Transparent
                                    }
                                    val borderColor = when {
                                        isSelected -> CianTech
                                        isToday -> KynectiaLime.copy(alpha = 0.8f)
                                        count > 0 -> CianTech.copy(alpha = 0.45f)
                                        else -> Color.Transparent
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(bgColor)
                                            .then(
                                                if (borderColor != Color.Transparent) {
                                                    Modifier.border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                                } else Modifier
                                            )
                                            .clickable { onSelectDate(dayDate) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = "${dayDate.dayOfMonth}",
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected || count > 0 || isToday) FontWeight.Black else FontWeight.Medium,
                                                color = when {
                                                    isSelected -> Blanco
                                                    count > 0 -> TextPrimary
                                                    isToday -> KynectiaLime
                                                    else -> TextSecondary
                                                }
                                            )
                                            if (count > 0) {
                                                Spacer(modifier = Modifier.height(2.dp))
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

                    // Leyenda sutil
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(KynectiaLime))
                            Text("Día con entrenamiento", fontSize = 10.sp, color = TextMuted)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(AzulElectrico)
                            )
                            Text("Fecha seleccionada", fontSize = 10.sp, color = TextMuted)
                        }
                    }
                }
            }
        }
    }
}
