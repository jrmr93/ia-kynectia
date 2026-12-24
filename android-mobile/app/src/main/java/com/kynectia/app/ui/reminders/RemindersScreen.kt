package com.kynectia.app.ui.reminders

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.ReminderItem
import com.kynectia.app.data.model.SaveReminderRequest
import com.kynectia.app.data.model.ToggleReminderRequest
import com.kynectia.app.data.model.WorkoutRoutine
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.reminders.ReminderAlarmScheduler
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class CategoryMeta(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)

private val REMINDER_CATEGORIES = listOf(
    CategoryMeta("weight", "Peso", Icons.Default.MonitorWeight, Color(0xFF34D399)),
    CategoryMeta("workout", "Entreno", Icons.Default.FitnessCenter, CianTech),
    CategoryMeta("water", "Agua", Icons.Default.WaterDrop, Color(0xFF38BDF8)),
    CategoryMeta("nutrition", "Comida", Icons.Default.Restaurant, Color(0xFFFBBF24)),
    CategoryMeta("supplement", "Suplemento", Icons.Default.Medication, Color(0xFFA78BFA)),
    CategoryMeta("custom", "Otro", Icons.Default.NotificationsActive, KynectiaLime)
)

private fun categoryMeta(id: String): CategoryMeta =
    REMINDER_CATEGORIES.find { it.id == id } ?: REMINDER_CATEGORIES.last()

private val DAY_LABELS = listOf(
    1 to "L",
    2 to "M",
    3 to "X",
    4 to "J",
    5 to "V",
    6 to "S",
    7 to "D"
)

private val INTERVAL_PRESETS = listOf(30, 60, 90, 120, 180, 240)

private fun fmtTime(h: Int, m: Int): String = String.format(Locale.US, "%02d:%02d", h.coerceIn(0, 23), m.coerceIn(0, 59))

@Composable
fun RemindersScreen(
    repository: TrainingRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userId = remember { repository.getSessionManager().getUserProfile().id }
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val refreshTrigger by TrainingRepository.remindersRefreshTrigger.collectAsState()
    val workouts by repository.cachedWorkoutsFlow.collectAsState()

    val maxReminders = subscription.features.maxReminders
    val allowReminders = subscription.features.allowReminders

    var reminders by remember { mutableStateOf(ReminderAlarmScheduler.loadCached(context)) }
    var isLoading by remember { mutableStateOf(true) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ReminderItem?>(null) }
    var pendingDelete by remember { mutableStateOf<ReminderItem?>(null) }
    val canExactAlarm = remember(showEditor) { ReminderAlarmScheduler.canScheduleExactAlarms(context) }

    fun loadReminders() {
        if (userId <= 0) {
            isLoading = false
            return
        }
        scope.launch {
            isLoading = true
            try {
                val res = withContext(Dispatchers.IO) {
                    ApiClient.getService(context).getReminders(userId)
                }
                if (res.success && res.data != null) {
                    reminders = res.data.items
                    ReminderAlarmScheduler.saveAndRescheduleAll(context, res.data.items)
                }
            } catch (e: Exception) {
                feedbackMsg = "Mostrando copia local (${e.message ?: "sin conexión"})"
                isError = false
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit, refreshTrigger) {
        ReminderAlarmScheduler.ensureChannels(context)
        loadReminders()
    }

    val openNewFromTemplate: (ReminderItem) -> Unit = { tpl ->
        if (!allowReminders) {
            feedbackMsg = "Tu plan \"${subscription.planName}\" no incluye recordatorios."
            isError = true
        } else if (maxReminders != null && reminders.size >= maxReminders) {
            feedbackMsg = "Alcanzaste el límite de $maxReminders recordatorio(s) en tu plan \"${subscription.planName}\"."
            isError = true
        } else {
            editingItem = tpl.copy(id = 0)
            showEditor = true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = DarkBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    openNewFromTemplate(
                        ReminderItem(
                            title = "",
                            category = "custom",
                            hour = 8,
                            minute = 0,
                            days_of_week = listOf(1, 2, 3, 4, 5, 6, 7),
                            is_enabled = true
                        )
                    )
                },
                containerColor = KynectiaLime,
                contentColor = Blanco
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nuevo recordatorio")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Encabezado
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    KynectiaBrandLogo(size = 32.dp, showText = true, horizontal = true)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "RECORDATORIOS Y ALARMAS",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = if (maxReminders != null) "${reminders.size} / $maxReminders en ${subscription.planName}"
                        else "${reminders.size} configurados (ilimitado)",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = { loadReminders() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = CianTech)
                }
            }

            // Aviso si Android 12+ no ha otorgado alarmas exactas
            if (!canExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Surface(
                    color = Color(0x28F59E0B),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0x66F59E0B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Alarm, contentDescription = null, tint = Color(0xFFFBBF24))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Permiso de alarmas exactas", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Actívalo para que suenen al segundo exacto con la app cerrada.", color = TextSecondary, fontSize = 10.sp)
                        }
                        TextButton(onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                            } catch (_: Exception) {}
                        }) {
                            Text("Activar", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (!feedbackMsg.isNullOrBlank()) {
                Surface(
                    color = if (isError) Color(0x33EF4444) else Color(0x2810B981),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(feedbackMsg!!, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { feedbackMsg = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Plantillas rápidas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    ReminderItem(title = "Pesaje matutino", category = "weight", hour = 7, minute = 0, is_alarm_style = true),
                    ReminderItem(title = "Tomar agua", description = "Bebe 1 vaso de agua", category = "water", hour = 8, minute = 0, interval_minutes = 120, end_hour = 20, end_minute = 0, notify_on_tv = true),
                    ReminderItem(title = "Hora de entrenar", category = "workout", hour = 18, minute = 0, days_of_week = listOf(1, 2, 3, 4, 5), is_alarm_style = true, notify_on_tv = true),
                    ReminderItem(title = "Comida / Proteína", category = "nutrition", hour = 13, minute = 0)
                ).forEach { tpl ->
                    val meta = categoryMeta(tpl.category)
                    AssistChip(
                        onClick = { openNewFromTemplate(tpl) },
                        label = { Text("+ ${tpl.title}", fontSize = 11.sp, color = TextPrimary) },
                        leadingIcon = { Icon(meta.icon, contentDescription = null, tint = meta.color, modifier = Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface),
                        border = BorderStroke(1.dp, DarkBorder)
                    )
                }
            }

            if (isLoading && reminders.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CianTech)
                }
            } else if (reminders.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.NotificationsNone, contentDescription = null, tint = CianTech, modifier = Modifier.size(44.dp))
                            Text("Aún no tienes recordatorios", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Toca una plantilla rápida o el botón + para programar alarmas exactas que funcionen incluso con la app cerrada.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    items(reminders, key = { it.id }) { item ->
                        val meta = categoryMeta(item.category)
                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                1.dp,
                                if (item.is_enabled) meta.color.copy(alpha = 0.45f) else DarkBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingItem = item
                                    showEditor = true
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = meta.color.copy(alpha = 0.16f),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(meta.icon, contentDescription = null, tint = meta.color, modifier = Modifier.size(20.dp))
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = if (item.interval_minutes != null && item.end_hour != null && item.end_minute != null) {
                                                    "${fmtTime(item.hour, item.minute)}–${fmtTime(item.end_hour, item.end_minute)}"
                                                } else fmtTime(item.hour, item.minute),
                                                color = if (item.is_enabled) TextPrimary else TextMuted,
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                            if (item.is_alarm_style) {
                                                Surface(shape = RoundedCornerShape(6.dp), color = Color(0x33F59E0B)) {
                                                    Text("ALARMA", color = Color(0xFFFBBF24), fontSize = 8.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                                }
                                            }
                                            if (item.notify_on_tv) {
                                                Surface(shape = RoundedCornerShape(6.dp), color = CianTech.copy(alpha = 0.2f)) {
                                                    Text("TV", color = CianTech, fontSize = 8.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                                }
                                            }
                                        }
                                        Text(
                                            text = item.title,
                                            color = if (item.is_enabled) TextPrimary else TextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                if (item.interval_minutes != null) {
                                                    append("Cada ${item.interval_minutes} min • ")
                                                }
                                                append(ReminderAlarmScheduler.formatNextLabel(item))
                                                item.linked_routine_name?.let { append(" • $it") }
                                            },
                                            color = if (item.is_enabled) meta.color else TextMuted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Switch(
                                        checked = item.is_enabled,
                                        onCheckedChange = { enabled ->
                                            scope.launch {
                                                try {
                                                    val res = withContext(Dispatchers.IO) {
                                                        ApiClient.getService(context).toggleReminder(
                                                            item.id,
                                                            ToggleReminderRequest(user_id = userId, is_enabled = enabled)
                                                        )
                                                    }
                                                    if (res.success && res.data != null) {
                                                        val updated = reminders.map { if (it.id == item.id) res.data else it }
                                                        reminders = updated
                                                        ReminderAlarmScheduler.saveAndRescheduleAll(context, updated)
                                                    }
                                                } catch (e: Exception) {
                                                    feedbackMsg = e.message ?: "No se pudo cambiar el estado."
                                                    isError = true
                                                }
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Blanco,
                                            checkedTrackColor = KynectiaLime,
                                            uncheckedThumbColor = TextSecondary,
                                            uncheckedTrackColor = DarkSurfaceVariant
                                        )
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (item.days_of_week.isEmpty()) {
                                            Text("Una sola vez", color = TextMuted, fontSize = 10.sp)
                                        } else {
                                            DAY_LABELS.forEach { (d, lbl) ->
                                                val active = d in item.days_of_week
                                                Surface(
                                                    shape = CircleShape,
                                                    color = if (active) meta.color.copy(alpha = 0.25f) else DarkSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            lbl,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (active) meta.color else TextMuted
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row {
                                        IconButton(
                                            onClick = { editingItem = item; showEditor = true },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = TextSecondary, modifier = Modifier.size(17.dp))
                                        }
                                        IconButton(
                                            onClick = { pendingDelete = item },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar", tint = Color(0xFFF87171), modifier = Modifier.size(17.dp))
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

    if (showEditor && editingItem != null) {
        ReminderEditorDialog(
            initial = editingItem!!,
            routines = workouts,
            onDismiss = { showEditor = false; editingItem = null },
            onSave = { req, editId ->
                scope.launch {
                    try {
                        val res = withContext(Dispatchers.IO) {
                            if (editId > 0) {
                                ApiClient.getService(context).updateReminder(editId, req.copy(user_id = userId))
                            } else {
                                ApiClient.getService(context).createReminder(req.copy(user_id = userId))
                            }
                        }
                        if (res.success) {
                            showEditor = false
                            editingItem = null
                            feedbackMsg = if (editId > 0) "Recordatorio actualizado." else "Recordatorio creado y alarma programada."
                            isError = false
                            loadReminders()
                        } else {
                            feedbackMsg = res.message ?: "No se pudo guardar."
                            isError = true
                        }
                    } catch (e: Exception) {
                        feedbackMsg = e.message ?: "Error guardando recordatorio."
                        isError = true
                    }
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = DarkSurface,
            title = { Text("Eliminar recordatorio", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("¿Eliminar \"${target.title}\" y cancelar su alarma?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        val delId = target.id
                        pendingDelete = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    ApiClient.getService(context).deleteReminder(delId, userId)
                                }
                                ReminderAlarmScheduler.cancelReminder(context, delId)
                                val next = reminders.filterNot { it.id == delId }
                                reminders = next
                                ReminderAlarmScheduler.saveAndRescheduleAll(context, next)
                                feedbackMsg = "Recordatorio eliminado."
                                isError = false
                            } catch (e: Exception) {
                                feedbackMsg = e.message ?: "Error eliminando."
                                isError = true
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Blanco)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancelar", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ReminderEditorDialog(
    initial: ReminderItem,
    routines: List<WorkoutRoutine>,
    onDismiss: () -> Unit,
    onSave: (SaveReminderRequest, Int) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var description by remember { mutableStateOf(initial.description.orEmpty()) }
    var category by remember { mutableStateOf(initial.category) }
    var hour by remember { mutableIntStateOf(initial.hour) }
    var minute by remember { mutableIntStateOf(initial.minute) }
    var isInterval by remember { mutableStateOf(initial.interval_minutes != null) }
    var intervalMinutes by remember { mutableIntStateOf(initial.interval_minutes ?: 120) }
    var endHour by remember { mutableIntStateOf(initial.end_hour ?: 20) }
    var endMinute by remember { mutableIntStateOf(initial.end_minute ?: 0) }
    var selectedDays by remember { mutableStateOf(initial.days_of_week.toSet()) }
    var soundEnabled by remember { mutableStateOf(initial.sound_enabled) }
    var vibrationEnabled by remember { mutableStateOf(initial.vibration_enabled) }
    var isAlarmStyle by remember { mutableStateOf(initial.is_alarm_style) }
    var notifyOnTv by remember { mutableStateOf(initial.notify_on_tv) }
    var linkedRoutineId by remember { mutableStateOf(initial.linked_routine_id) }
    var localError by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initial.id > 0) "Editar recordatorio" else "Nuevo recordatorio",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )

                if (!localError.isNullOrBlank()) {
                    Text(localError!!, color = Color(0xFFF87171), fontSize = 12.sp)
                }

                // Categorías
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    REMINDER_CATEGORIES.forEach { meta ->
                        FilterChip(
                            selected = category == meta.id,
                            onClick = {
                                category = meta.id
                                if (title.isBlank()) title = meta.label
                            },
                            label = { Text(meta.label, fontSize = 11.sp) },
                            leadingIcon = { Icon(meta.icon, contentDescription = null, modifier = Modifier.size(15.dp)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Nota opcional") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                // Modo hora fija vs intervalo
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isInterval,
                        onClick = { isInterval = false },
                        label = { Text("Hora fija") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = isInterval,
                        onClick = { isInterval = true },
                        label = { Text("Por intervalo") },
                        modifier = Modifier.weight(1f)
                    )
                }

                TimeStepperRow(
                    label = if (isInterval) "Hora inicio" else "Hora de alarma",
                    hour = hour,
                    minute = minute,
                    onChange = { h, m -> hour = h; minute = m }
                )

                if (isInterval) {
                    TimeStepperRow(
                        label = "Hora fin",
                        hour = endHour,
                        minute = endMinute,
                        onChange = { h, m -> endHour = h; endMinute = m }
                    )
                    Text("Repetir cada:", color = TextSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        INTERVAL_PRESETS.forEach { mins ->
                            FilterChip(
                                selected = intervalMinutes == mins,
                                onClick = { intervalMinutes = mins },
                                label = { Text(if (mins < 60) "${mins}m" else "${mins / 60}h", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // Días
                Text("Días (sin seleccionar = una sola vez)", color = TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DAY_LABELS.forEach { (d, lbl) ->
                        val active = d in selectedDays
                        Surface(
                            shape = CircleShape,
                            color = if (active) CianTech else DarkSurfaceVariant,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable {
                                    selectedDays = if (active) selectedDays - d else selectedDays + d
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(lbl, color = if (active) DarkBackground else TextPrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Rutina vinculada si es entrenamiento
                if (category == "workout" && routines.isNotEmpty()) {
                    Text("Rutina vinculada (opcional):", color = TextSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = linkedRoutineId == null,
                            onClick = { linkedRoutineId = null },
                            label = { Text("Ninguna", fontSize = 11.sp) }
                        )
                        routines.take(15).forEach { r ->
                            FilterChip(
                                selected = linkedRoutineId == r.id,
                                onClick = { linkedRoutineId = r.id },
                                label = { Text(r.name, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = DarkBorder)

                SwitchOptionRow("Alarma sonora fuerte", "Usa el canal de alarma del teléfono", isAlarmStyle) { isAlarmStyle = it }
                SwitchOptionRow("Sonido", "Reproducir tono al sonar", soundEnabled) { soundEnabled = it }
                SwitchOptionRow("Vibración", "Vibrar al activar el recordatorio", vibrationEnabled) { vibrationEnabled = it }
                SwitchOptionRow("Avisar también en TV", "Sincroniza y muestra aviso en Android TV", notifyOnTv) { notifyOnTv = it }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("Cancelar", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            if (title.trim().isEmpty()) {
                                localError = "El título es obligatorio."
                                return@Button
                            }
                            if (isInterval && (endHour * 60 + endMinute) <= (hour * 60 + minute)) {
                                localError = "La hora final debe ser posterior a la hora inicial."
                                return@Button
                            }
                            onSave(
                                SaveReminderRequest(
                                    user_id = 0,
                                    title = title.trim(),
                                    description = description.trim().ifBlank { null },
                                    category = category,
                                    hour = hour,
                                    minute = minute,
                                    days_of_week = selectedDays.sorted(),
                                    interval_minutes = if (isInterval) intervalMinutes else null,
                                    end_hour = if (isInterval) endHour else null,
                                    end_minute = if (isInterval) endMinute else null,
                                    sound_enabled = soundEnabled,
                                    vibration_enabled = vibrationEnabled,
                                    is_alarm_style = isAlarmStyle,
                                    notify_on_tv = notifyOnTv,
                                    linked_routine_id = if (category == "workout") linkedRoutineId else null,
                                    is_enabled = initial.is_enabled
                                ),
                                initial.id
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Guardar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onChange: (Int, Int) -> Unit
) {
    var hourText by remember { mutableStateOf(String.format(Locale.US, "%02d", hour)) }
    var minuteText by remember { mutableStateOf(String.format(Locale.US, "%02d", minute)) }
    var hourFocused by remember { mutableStateOf(false) }
    var minuteFocused by remember { mutableStateOf(false) }

    LaunchedEffect(hour, hourFocused) {
        if (!hourFocused) hourText = String.format(Locale.US, "%02d", hour)
    }
    LaunchedEffect(minute, minuteFocused) {
        if (!minuteFocused) minuteText = String.format(Locale.US, "%02d", minute)
    }

    Surface(color = DarkSurfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("Escribe o usa −/+", color = TextSecondary, fontSize = 9.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                TextButton(onClick = { onChange((hour + 23) % 24, minute) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(30.dp)) { Text("−", fontSize = 17.sp) }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DarkBackground,
                    border = BorderStroke(1.dp, if (hourFocused) CianTech else DarkBorder),
                    modifier = Modifier.width(48.dp).height(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BasicTextField(
                            value = hourText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(2)
                                hourText = digits
                                digits.toIntOrNull()?.let { v ->
                                    onChange(v.coerceIn(0, 23), minute)
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(
                                color = TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            ),
                            cursorBrush = SolidColor(CianTech),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st ->
                                    hourFocused = st.isFocused
                                    if (!st.isFocused) {
                                        val parsed = hourText.toIntOrNull()?.coerceIn(0, 23) ?: hour
                                        onChange(parsed, minute)
                                        hourText = String.format(Locale.US, "%02d", parsed)
                                    }
                                }
                        )
                    }
                }
                TextButton(onClick = { onChange((hour + 1) % 24, minute) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(30.dp)) { Text("+", fontSize = 17.sp) }
                Text(":", color = CianTech, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 2.dp))
                TextButton(onClick = { onChange(hour, (minute + 55) % 60) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(30.dp)) { Text("−", fontSize = 17.sp) }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DarkBackground,
                    border = BorderStroke(1.dp, if (minuteFocused) CianTech else DarkBorder),
                    modifier = Modifier.width(48.dp).height(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BasicTextField(
                            value = minuteText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(2)
                                minuteText = digits
                                digits.toIntOrNull()?.let { v ->
                                    onChange(hour, v.coerceIn(0, 59))
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(
                                color = TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            ),
                            cursorBrush = SolidColor(CianTech),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st ->
                                    minuteFocused = st.isFocused
                                    if (!st.isFocused) {
                                        val parsed = minuteText.toIntOrNull()?.coerceIn(0, 59) ?: minute
                                        onChange(hour, parsed)
                                        minuteText = String.format(Locale.US, "%02d", parsed)
                                    }
                                }
                        )
                    }
                }
                TextButton(onClick = { onChange(hour, (minute + 5) % 60) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(30.dp)) { Text("+", fontSize = 17.sp) }
            }
        }
    }
}

@Composable
private fun SwitchOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Blanco,
                checkedTrackColor = CianTech,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = DarkSurfaceVariant
            )
        )
    }
}
