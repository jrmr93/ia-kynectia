package com.kynectia.tv.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvReminderItem
import com.kynectia.tv.data.TvSaveReminderRequest
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvToggleReminderRequest
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun tvReminderCategoryIcon(cat: String): Pair<ImageVector, Color> = when (cat.lowercase(Locale.ROOT)) {
    "weight" -> Icons.Default.MonitorWeight to Color(0xFF34D399)
    "workout" -> Icons.Default.FitnessCenter to CianTech
    "water" -> Icons.Default.WaterDrop to Color(0xFF38BDF8)
    "nutrition" -> Icons.Default.Restaurant to Color(0xFFFBBF24)
    "supplement" -> Icons.Default.Medication to Color(0xFFA78BFA)
    else -> Icons.Default.NotificationsActive to KynectiaLime
}

private val TV_DAY_LABELS = listOf(1 to "L", 2 to "M", 3 to "X", 4 to "J", 5 to "V", 6 to "S", 7 to "D")
private val TV_INTERVALS = listOf(30, 60, 90, 120, 180)
private fun fmtTvTime(h: Int, m: Int): String = String.format(Locale.US, "%02d:%02d", h.coerceIn(0, 23), m.coerceIn(0, 59))

/**
 * Modal completo de Recordatorios y Alarmas en Android TV.
 * 100% navegable con D-Pad, sincronizado en vivo con la app móvil y respetuoso de la orientación.
 */
@Composable
fun TvRemindersDialog(
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val refreshTrigger by TvTrainingRepository.remindersRefreshTrigger.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val maxReminders = subscription.features.maxReminders
    val closeFocus = remember { FocusRequester() }

    var items by remember { mutableStateOf<List<TvReminderItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<TvReminderItem?>(null) }
    var pendingDelete by remember { mutableStateOf<TvReminderItem?>(null) }

    fun resolveUserId(): Int =
        TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId ?: 0

    fun load() {
        val uid = resolveUserId()
        if (uid <= 0) {
            isLoading = false
            return
        }
        scope.launch {
            isLoading = true
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().getReminders(uid)
                }
                if (res.success && res.data != null) {
                    items = res.data.items
                    com.kynectia.tv.reminders.TvReminderAlarmScheduler.saveAndRescheduleAll(context, res.data.items)
                }
            } catch (e: Exception) {
                statusMsg = "Error cargando: ${e.message}"
                isError = true
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit, refreshTrigger) {
        load()
    }

    TvOrientedDialog(onDismissRequest = onDismiss, dismissOnClickOutside = false) {
        LaunchedEffect(Unit) {
            for (attempt in 1..6) {
                delay(if (attempt == 1) 80L else 100L)
                if (closeFocus.safeRequestFocus()) break
            }
        }
        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(22.dp))
                        Column {
                            Text("Recordatorios", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            Text(
                                if (maxReminders != null) "${items.size} / $maxReminders en ${subscription.planName}"
                                else "${items.size} configurados (ilimitado)",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    TvPillBtn("Cerrar", selected = true, icon = Icons.Default.Close, onClick = onDismiss, modifier = Modifier.focusRequester(closeFocus))
                }

                // Plantillas rápidas
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        TvReminderItem(title = "Pesaje matutino", category = "weight", hour = 7, minute = 0, is_alarm_style = true, notify_on_tv = false),
                        TvReminderItem(title = "Tomar agua", description = "Bebe 1 vaso", category = "water", hour = 8, minute = 0, interval_minutes = 120, end_hour = 20, end_minute = 0, notify_on_tv = true),
                        TvReminderItem(title = "Entrenamiento", category = "workout", hour = 18, minute = 0, days_of_week = listOf(1, 2, 3, 4, 5), is_alarm_style = true, notify_on_tv = true)
                    ).forEach { tpl ->
                        val (tplIcon, tplTint) = tvReminderCategoryIcon(tpl.category)
                        TvPillBtn(
                            label = "+ ${tpl.title}",
                            icon = tplIcon,
                            iconTint = tplTint,
                            onClick = {
                                if (maxReminders != null && items.size >= maxReminders) {
                                    statusMsg = "Límite de $maxReminders recordatorio(s) alcanzado en ${subscription.planName}."
                                    isError = true
                                } else {
                                    editingItem = tpl.copy(id = 0)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!statusMsg.isNullOrBlank()) {
                    Surface(
                        color = if (isError) Color(0x33FF5252) else Color(0x2800E676),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(statusMsg!!, color = TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KynectiaLime)
                    }
                } else if (items.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No hay recordatorios creados. Usa una plantilla rápida arriba.", color = TextSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (item.is_enabled) CianTech.copy(alpha = 0.45f) else DarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val (catIcon, catTint) = tvReminderCategoryIcon(item.category)
                                    Surface(
                                        color = catTint.copy(alpha = if (item.is_enabled) 0.2f else 0.08f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(catIcon, contentDescription = null, tint = if (item.is_enabled) catTint else TextMuted, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = if (item.interval_minutes != null && item.end_hour != null && item.end_minute != null) {
                                                    "${fmtTvTime(item.hour, item.minute)}–${fmtTvTime(item.end_hour, item.end_minute)}"
                                                } else fmtTvTime(item.hour, item.minute),
                                                color = if (item.is_enabled) TextPrimary else TextMuted,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                            if (item.notify_on_tv) {
                                                Surface(shape = RoundedCornerShape(6.dp), color = CianTech.copy(alpha = 0.2f)) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Icon(Icons.Default.Tv, contentDescription = null, tint = CianTech, modifier = Modifier.size(10.dp))
                                                        Text("TV ON", color = CianTech, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                                    }
                                                }
                                            }
                                            if (item.interval_minutes != null) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Icon(Icons.Default.Repeat, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(11.dp))
                                                    Text("c/${item.interval_minutes}m", color = KynectiaLime, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        Text(item.title, color = if (item.is_enabled) TextPrimary else TextSecondary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = if (item.days_of_week.isEmpty()) "Una sola vez" else TV_DAY_LABELS.filter { it.first in item.days_of_week }.joinToString(" ") { it.second },
                                            color = TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }

                                    TvPillBtn(
                                        label = if (item.is_enabled) "ON" else "OFF",
                                        icon = if (item.is_enabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                        selected = item.is_enabled,
                                        onClick = {
                                            val uid = resolveUserId()
                                            scope.launch {
                                                try {
                                                    val res = withContext(Dispatchers.IO) {
                                                        TvApiClient.getService().toggleReminder(
                                                            item.id,
                                                            TvToggleReminderRequest(user_id = uid, is_enabled = !item.is_enabled)
                                                        )
                                                    }
                                                    if (res.success && res.data != null) {
                                                        val updated = items.map { if (it.id == item.id) res.data else it }
                                                        items = updated
                                                        com.kynectia.tv.reminders.TvReminderAlarmScheduler.saveAndRescheduleAll(context, updated)
                                                    }
                                                } catch (_: Exception) {}
                                            }
                                        }
                                    )
                                    TvPillBtn("Editar", icon = Icons.Default.Edit, onClick = { editingItem = item })
                                    TvPillBtn("Borrar", icon = Icons.Default.DeleteOutline, onClick = { pendingDelete = item })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { initial ->
        TvReminderEditorDialog(
            initial = initial,
            onDismiss = { editingItem = null },
            onSave = { req, editId ->
                val uid = resolveUserId()
                scope.launch {
                    try {
                        val res = withContext(Dispatchers.IO) {
                            if (editId > 0) TvApiClient.getService().updateReminder(editId, req.copy(user_id = uid))
                            else TvApiClient.getService().createReminder(req.copy(user_id = uid))
                        }
                        if (res.success) {
                            editingItem = null
                            statusMsg = if (editId > 0) "Recordatorio actualizado." else "Recordatorio guardado y sincronizado."
                            isError = false
                            load()
                        } else {
                            statusMsg = res.message ?: "Error guardando."
                            isError = true
                        }
                    } catch (e: Exception) {
                        statusMsg = "Error: ${e.message}"
                        isError = true
                    }
                }
            }
        )
    }

    pendingDelete?.let { target ->
        val cancelFocus = remember { FocusRequester() }
        TvOrientedDialog(onDismissRequest = { pendingDelete = null }, dismissOnClickOutside = false) {
            LaunchedEffect(Unit) { delay(80); cancelFocus.safeRequestFocus() }
            Surface(color = DarkSurface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Color(0x66FF5252)), modifier = Modifier.padding(24.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("¿Eliminar \"${target.title}\"?", color = TextPrimary, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPillBtn("Cancelar", onClick = { pendingDelete = null }, modifier = Modifier.focusRequester(cancelFocus))
                        TvPillBtn("Eliminar", selected = true, onClick = {
                            val id = target.id
                            pendingDelete = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { TvApiClient.getService().deleteReminder(id, resolveUserId()) }
                                    val updated = items.filterNot { it.id == id }
                                    items = updated
                                    com.kynectia.tv.reminders.TvReminderAlarmScheduler.saveAndRescheduleAll(context, updated)
                                    statusMsg = "Recordatorio eliminado."
                                    isError = false
                                } catch (e: Exception) {
                                    statusMsg = "Error: ${e.message}"
                                    isError = true
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun TvReminderEditorDialog(
    initial: TvReminderItem,
    onDismiss: () -> Unit,
    onSave: (TvSaveReminderRequest, Int) -> Unit
) {
    var hour by remember { mutableIntStateOf(initial.hour) }
    var minute by remember { mutableIntStateOf(initial.minute) }
    var isInterval by remember { mutableStateOf(initial.interval_minutes != null) }
    var intervalMin by remember { mutableIntStateOf(initial.interval_minutes ?: 120) }
    var endHour by remember { mutableIntStateOf(initial.end_hour ?: 20) }
    var endMinute by remember { mutableIntStateOf(initial.end_minute ?: 0) }
    var selectedDays by remember { mutableStateOf(initial.days_of_week.toSet()) }
    var notifyOnTv by remember { mutableStateOf(initial.notify_on_tv) }
    var isAlarm by remember { mutableStateOf(initial.is_alarm_style) }
    val saveFocus = remember { FocusRequester() }

    TvOrientedDialog(onDismissRequest = onDismiss, dismissOnClickOutside = false) {
        LaunchedEffect(Unit) { delay(80); saveFocus.safeRequestFocus() }
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (initial.id > 0) "Editar: ${initial.title}" else "Nuevo: ${initial.title}", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Black)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvPillBtn("Hora fija", selected = !isInterval, onClick = { isInterval = false }, modifier = Modifier.weight(1f))
                    TvPillBtn("Intervalo", selected = isInterval, onClick = { isInterval = true }, modifier = Modifier.weight(1f))
                }

                TvTimeRow(if (isInterval) "Inicio" else "Hora", hour, minute) { h, m -> hour = h; minute = m }
                if (isInterval) {
                    TvTimeRow("Fin", endHour, endMinute) { h, m -> endHour = h; endMinute = m }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TV_INTERVALS.forEach { mins ->
                            TvPillBtn(if (mins < 60) "${mins}m" else "${mins / 60}h", selected = intervalMin == mins, onClick = { intervalMin = mins }, modifier = Modifier.weight(1f))
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TV_DAY_LABELS.forEach { (d, lbl) ->
                        val active = d in selectedDays
                        TvPillBtn(lbl, selected = active, onClick = { selectedDays = if (active) selectedDays - d else selectedDays + d }, modifier = Modifier.weight(1f))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvPillBtn(if (notifyOnTv) "Avisar en TV: SÍ" else "Avisar en TV: NO", selected = notifyOnTv, onClick = { notifyOnTv = !notifyOnTv }, modifier = Modifier.weight(1f))
                    TvPillBtn(if (isAlarm) "Modo: ALARMA" else "Modo: NORMAL", selected = isAlarm, onClick = { isAlarm = !isAlarm }, modifier = Modifier.weight(1f))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPillBtn("Cancelar", onClick = onDismiss, modifier = Modifier.weight(1f))
                    TvPillBtn(
                        label = "Guardar",
                        selected = true,
                        onClick = {
                            onSave(
                                TvSaveReminderRequest(
                                    user_id = 0,
                                    title = initial.title,
                                    description = initial.description,
                                    category = initial.category,
                                    hour = hour,
                                    minute = minute,
                                    days_of_week = selectedDays.sorted(),
                                    interval_minutes = if (isInterval) intervalMin else null,
                                    end_hour = if (isInterval) endHour else null,
                                    end_minute = if (isInterval) endMinute else null,
                                    sound_enabled = true,
                                    vibration_enabled = true,
                                    is_alarm_style = isAlarm,
                                    notify_on_tv = notifyOnTv,
                                    linked_routine_id = initial.linked_routine_id,
                                    is_enabled = initial.is_enabled
                                ),
                                initial.id
                            )
                        },
                        modifier = Modifier.weight(1f).focusRequester(saveFocus)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvTimeRow(label: String, hour: Int, minute: Int, onChange: (Int, Int) -> Unit) {
    var showNativePicker by remember { mutableStateOf(false) }

    Surface(
        onClick = { showNativePicker = true },
        color = DarkSurfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                Column {
                    Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Pulsa OK para elegir hora", color = TextSecondary, fontSize = 10.sp)
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = DarkBackground,
                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f))
            ) {
                Text(
                    text = fmtTvTime(hour, minute),
                    color = CianTech,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }

    if (showNativePicker) {
        TvNativeTimePickerDialog(
            title = "Seleccionar hora ($label)",
            initialHour = hour,
            initialMinute = minute,
            onDismiss = { showNativePicker = false },
            onConfirm = { h, m ->
                onChange(h, m)
                showNativePicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvNativeTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = true
    )
    var useDial by remember { mutableStateOf(false) }
    val confirmFocus = remember { FocusRequester() }

    TvOrientedDialog(onDismissRequest = onDismiss, dismissOnClickOutside = false) {
        LaunchedEffect(Unit) {
            delay(100)
            confirmFocus.safeRequestFocus()
        }
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.7f)),
            modifier = Modifier
                .widthIn(min = 320.dp, max = 420.dp)
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Black)
                    TvPillBtn(
                        label = if (useDial) "Teclado" else "Reloj",
                        onClick = { useDial = !useDial }
                    )
                }

                val pickerColors = TimePickerDefaults.colors(
                    clockDialColor = DarkBackground,
                    clockDialSelectedContentColor = DarkBackground,
                    clockDialUnselectedContentColor = TextPrimary,
                    selectorColor = CianTech,
                    containerColor = DarkSurface,
                    periodSelectorBorderColor = CianTech,
                    timeSelectorSelectedContainerColor = CianTech.copy(alpha = 0.22f),
                    timeSelectorUnselectedContainerColor = DarkBackground,
                    timeSelectorSelectedContentColor = CianTech,
                    timeSelectorUnselectedContentColor = TextPrimary
                )

                if (useDial) {
                    TimePicker(state = state, colors = pickerColors)
                } else {
                    TimeInput(state = state, colors = pickerColors)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvPillBtn("Cancelar", onClick = onDismiss, modifier = Modifier.weight(1f))
                    TvPillBtn(
                        label = "Aceptar",
                        selected = true,
                        onClick = { onConfirm(state.hour, state.minute) },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(confirmFocus)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPillBtn(
    label: String,
    selected: Boolean = false,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val textColor = if (focused || selected) Color.White else TextPrimary
    Surface(
        onClick = onClick,
        color = when {
            focused -> KynectiaBlue
            selected -> KynectiaLime.copy(alpha = 0.25f)
            else -> DarkSurfaceVariant
        },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (focused) 2.5.dp else 1.dp, when {
            focused -> Color.White
            selected -> KynectiaLime
            else -> Color(0x33FFFFFF)
        }),
        modifier = modifier.onFocusChanged { focused = it.isFocused }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (focused) Color.White else (iconTint ?: textColor), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(label, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
