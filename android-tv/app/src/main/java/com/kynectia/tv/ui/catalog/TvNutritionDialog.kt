package com.kynectia.tv.ui.catalog

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.data.*
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.common.TvOrientedDialog
import com.kynectia.tv.ui.common.safeRequestFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

private val TvProteinColor = Color(0xFF34D399)
private val TvCarbsColor = Color(0xFFFBBF24)
private val TvFatColor = Color(0xFFFB7185)
private val TvWaterColor = Color(0xFF38BDF8)

private fun tvFmt(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

private val TV_DEFAULT_MEAL_SLOTS = listOf("Desayuno", "Almuerzo", "Cena", "Snacks")

private fun tvMealLabel(t: String): String {
    val clean = t.trim()
    return when (clean.lowercase(Locale.ROOT)) {
        "breakfast" -> "Desayuno"
        "lunch" -> "Almuerzo"
        "dinner" -> "Cena"
        "snack", "snacks" -> "Snacks"
        else -> clean.ifBlank { "Comida 1" }
    }
}

private fun tvPresetMealSlots(count: Int): List<String> = when (count) {
    3 -> listOf("Desayuno", "Almuerzo", "Cena")
    4 -> listOf("Desayuno", "Almuerzo", "Cena", "Snacks")
    5 -> listOf("Desayuno", "Media mañana", "Almuerzo", "Merienda", "Cena")
    6 -> listOf("Comida 1", "Comida 2", "Comida 3", "Comida 4", "Comida 5", "Comida 6")
    else -> (1..count.coerceIn(1, 20)).map { "Comida $it" }
}

private fun tvDefaultMealType(slots: List<String>): String {
    if (slots.isEmpty()) return "Almuerzo"
    val h = LocalTime.now(ZoneId.of("America/Guayaquil")).hour
    val preferred = when {
        h in 5..10 -> listOf("desayuno", "comida 1")
        h in 11..15 -> listOf("almuerzo", "comida 2", "comida 3")
        h in 18..22 -> listOf("cena", "comida 4", "comida 5")
        else -> listOf("snack", "merienda", "media mañana")
    }
    slots.firstOrNull { s -> preferred.any { s.lowercase(Locale.ROOT).contains(it) } }?.let { return it }
    val idx = ((h - 6).coerceAtLeast(0) * slots.size / 17).coerceIn(0, slots.lastIndex)
    return slots[idx]
}

/**
 * Modal completo de Alimentación en Android TV.
 * Respeta la orientación configurada (0°/90°/180°/270°), navegación 100% D-Pad y sincronización SSE en vivo.
 */
@Composable
fun TvNutritionDialog(
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val closeFocus = remember { FocusRequester() }
    val refreshTrigger by TvTrainingRepository.nutritionRefreshTrigger.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val allowNutrition = subscription.features.allowNutritionModule

    var activeTab by remember { mutableIntStateOf(0) } // 0=Hoy, 1=Estadísticas, 2=Metas
    var daily by remember { mutableStateOf<TvNutritionDailyResponse?>(null) }
    var foods by remember { mutableStateOf<List<TvFoodCatalogItem>>(emptyList()) }
    var stats by remember { mutableStateOf<TvNutritionStatsResponse?>(null) }
    var statsRange by remember { mutableStateOf("7d") }
    var isLoading by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now(ZoneId.of("America/Guayaquil")) }
    var selectedDate by remember { mutableStateOf(today) }
    var showCalendar by remember { mutableStateOf(false) }

    fun resolveUserId(): Int =
        TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId ?: 0

    fun loadDaily(targetDate: LocalDate = selectedDate) {
        val uid = resolveUserId()
        if (uid <= 0 || !allowNutrition) {
            isLoading = false
            return
        }
        scope.launch {
            isLoading = true
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().getNutritionDaily(userId = uid, date = targetDate.toString())
                }
                if (res.success && res.data != null) daily = res.data
            } catch (_: Exception) {
                statusMsg = "Sin conexión con el servidor"
                isError = true
            } finally {
                isLoading = false
            }
        }
    }

    fun loadFoods() {
        val uid = resolveUserId()
        if (uid <= 0 || !allowNutrition) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().getNutritionFoods(userId = uid)
                }
                if (res.success && res.data != null) {
                    val quickKeys = listOf("whey", "huevo", "pechuga", "banano", "avena", "manzana", "yogur")
                    val preferred = res.data.filter { f -> quickKeys.any { k -> f.name.lowercase().contains(k) } }
                    foods = (preferred.ifEmpty { res.data }).take(8)
                }
            } catch (_: Exception) {}
        }
    }

    fun loadStats(range: String = statsRange) {
        val uid = resolveUserId()
        if (uid <= 0 || !allowNutrition) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().getNutritionStats(userId = uid, range = range)
                }
                if (res.success && res.data != null) stats = res.data
            } catch (_: Exception) {}
        }
    }

    fun addWater(amountMl: Int) {
        val uid = resolveUserId()
        if (uid <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().addNutritionWater(
                        TvAddNutritionWaterRequest(user_id = uid, log_date = selectedDate.toString(), amount_ml = amountMl)
                    )
                }
                if (res.success) {
                    statusMsg = "+$amountMl ml de agua registrados"
                    isError = false
                    loadDaily()
                    if (activeTab == 1) loadStats(statsRange)
                }
            } catch (_: Exception) {
                statusMsg = "No se pudo registrar agua"
                isError = true
            }
        }
    }

    fun undoLastWater() {
        val uid = resolveUserId()
        val last = daily?.water_logs?.firstOrNull() ?: return
        if (uid <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().deleteNutritionWater(id = last.id, userId = uid)
                }
                if (res.success) {
                    statusMsg = "Se quitó la última toma (${last.amount_ml} ml)"
                    isError = false
                    loadDaily()
                    if (activeTab == 1) loadStats(statsRange)
                } else {
                    statusMsg = res.message ?: "No se pudo quitar el agua"
                    isError = true
                }
            } catch (_: Exception) {
                statusMsg = "No se pudo quitar el agua"
                isError = true
            }
        }
    }

    fun quickAddFood(item: TvFoodCatalogItem, mealType: String) {
        val uid = resolveUserId()
        if (uid <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().createNutritionLog(
                        TvCreateNutritionLogRequest(
                            user_id = uid,
                            log_date = selectedDate.toString(),
                            meal_type = tvMealLabel(mealType),
                            food_id = item.id,
                            food_name = item.name,
                            quantity = item.serving_size,
                            unit = item.serving_unit,
                            calories = item.calories,
                            protein_g = item.protein_g,
                            carbs_g = item.carbs_g,
                            fat_g = item.fat_g,
                            fiber_g = item.fiber_g,
                            source = "catalog"
                        )
                    )
                }
                if (res.success) {
                    statusMsg = "Agregado en $mealType: ${item.name} (${item.calories.toInt()} kcal)"
                    isError = false
                    loadDaily()
                    if (activeTab == 1) loadStats(statsRange)
                }
            } catch (_: Exception) {
                statusMsg = "Error agregando alimento"
                isError = true
            }
        }
    }

    fun deleteLog(logId: Int) {
        val uid = resolveUserId()
        if (uid <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    TvApiClient.getService().deleteNutritionLog(id = logId, userId = uid)
                }
                if (res.success) {
                    statusMsg = "Registro eliminado"
                    isError = false
                    loadDaily()
                }
            } catch (_: Exception) {}
        }
    }

    TvOrientedDialog(
        onDismissRequest = onDismiss,
        dismissOnClickOutside = false
    ) {
        LaunchedEffect(selectedDate) {
            loadDaily(selectedDate)
        }
        LaunchedEffect(Unit) {
            loadFoods()
            for (attempt in 1..8) {
                delay(if (attempt == 1) 90L else 90L)
                if (closeFocus.safeRequestFocus()) break
            }
        }
        LaunchedEffect(refreshTrigger) {
            if (refreshTrigger > 0L) {
                loadDaily()
                if (activeTab == 1) loadStats(statsRange)
            }
        }
        LaunchedEffect(activeTab, statsRange) {
            if (activeTab == 1 && allowNutrition) loadStats(statsRange)
        }

        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Restaurant, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(22.dp))
                        Text("Alimentación", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    TvFocusButton(
                        label = "Cerrar",
                        icon = Icons.Default.Close,
                        onClick = onDismiss,
                        containerColor = DarkSurface,
                        modifier = Modifier.focusRequester(closeFocus)
                    )
                }

                if (!allowNutrition) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(44.dp))
                            Text("Módulo no incluido en tu plan", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "Tu plan (${subscription.planName}) no incluye el seguimiento de alimentación y calorías.",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    return@Column
                }

                // Tabs con iconos
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "Hoy" to Icons.Default.RestaurantMenu,
                        "Estadísticas" to Icons.Default.BarChart,
                        "Metas" to Icons.Default.Tune
                    ).forEachIndexed { idx, (title, icon) ->
                        TvFocusButton(
                            label = title,
                            icon = icon,
                            onClick = { activeTab = idx },
                            containerColor = if (activeTab == idx) CianTech else DarkSurface,
                            contentColor = if (activeTab == idx) Color.Black else TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                statusMsg?.let { msg ->
                    Text(
                        text = msg,
                        color = if (isError) Color(0xFFF87171) else KynectiaLime,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                when (activeTab) {
                    0 -> TvNutritionTodayContent(
                        selectedDate = selectedDate,
                        today = today,
                        daily = daily,
                        quickFoods = foods,
                        isLoading = isLoading,
                        onPrevDay = { selectedDate = selectedDate.minusDays(1) },
                        onNextDay = { selectedDate = selectedDate.plusDays(1) },
                        onOpenCalendar = { showCalendar = true },
                        onAddWater = { addWater(it) },
                        onUndoWater = { undoLastWater() },
                        onQuickAddFood = { item, meal -> quickAddFood(item, meal) },
                        onDeleteLog = { deleteLog(it) },
                        modifier = Modifier.weight(1f)
                    )

                    1 -> TvNutritionStatsContent(
                        range = statsRange,
                        stats = stats,
                        onSelectRange = { statsRange = it },
                        modifier = Modifier.weight(1f)
                    )

                    2 -> TvNutritionGoalsContent(
                        userId = resolveUserId(),
                        currentGoal = daily?.goal ?: TvNutritionGoalDto(),
                        onFeedback = { msg, err ->
                            statusMsg = msg
                            isError = err
                            if (!err) loadDaily()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showCalendar) {
        TvNutritionCalendarDialog(
            selectedDate = selectedDate,
            today = today,
            onDismiss = { showCalendar = false },
            onSelectDate = { d ->
                selectedDate = d
                showCalendar = false
            }
        )
    }
}

@Composable
private fun tvFormatDateEs(date: LocalDate, today: LocalDate): String {
    val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    val short = "${date.dayOfMonth} ${months[date.monthValue - 1]}"
    return when (date) {
        today -> "Hoy · $short"
        today.minusDays(1) -> "Ayer · $short"
        today.plusDays(1) -> "Mañana · $short"
        else -> "${date.dayOfMonth} ${months[date.monthValue - 1]} ${date.year}"
    }
}

@Composable
private fun TvNutritionCalendarDialog(
    selectedDate: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    var displayedMonth by remember { mutableStateOf(java.time.YearMonth.from(selectedDate)) }
    val monthNames = remember {
        listOf(
            "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
            "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
        )
    }
    val dayHeaders = remember { listOf("L", "M", "X", "J", "V", "S", "D") }
    val todayBtnFocus = remember { FocusRequester() }

    TvOrientedDialog(onDismissRequest = onDismiss, dismissOnClickOutside = false) {
        LaunchedEffect(Unit) {
            delay(80)
            todayBtnFocus.safeRequestFocus()
        }
        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(0.86f).widthIn(max = 460.dp).padding(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                        Text("Calendario de Alimentación", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    TvFocusButton("Cerrar", onClick = onDismiss, icon = Icons.Default.Close)
                }
                Text(
                    "Visualiza cualquier día o elige una fecha futura para programar comidas.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TvFocusButton("◀", onClick = { displayedMonth = displayedMonth.minusMonths(1) })
                    Text(
                        "${monthNames[displayedMonth.monthValue - 1]} ${displayedMonth.year}",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TvFocusButton("▶", onClick = { displayedMonth = displayedMonth.plusMonths(1) })
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    dayHeaders.forEach { d ->
                        Text(d, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
                val firstDay = displayedMonth.atDay(1)
                val offset = firstDay.dayOfWeek.value - 1
                val daysInMonth = displayedMonth.lengthOfMonth()
                val rows = (offset + daysInMonth + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (c in 0 until 7) {
                                val dayNum = r * 7 + c - offset + 1
                                if (dayNum < 1 || dayNum > daysInMonth) {
                                    Spacer(modifier = Modifier.weight(1f).height(34.dp))
                                } else {
                                    val cellDate = displayedMonth.atDay(dayNum)
                                    val isSel = cellDate == selectedDate
                                    val isToday = cellDate == today
                                    var focused by remember(cellDate) { mutableStateOf(false) }
                                    Surface(
                                        onClick = { onSelectDate(cellDate) },
                                        color = when {
                                            focused -> KynectiaLime
                                            isSel -> CianTech
                                            isToday -> CianTech.copy(alpha = 0.25f)
                                            else -> DarkSurface
                                        },
                                        shape = RoundedCornerShape(7.dp),
                                        border = BorderStroke(
                                            if (focused) 2.dp else 1.dp,
                                            if (focused) Color.White else if (isToday || isSel) CianTech else Color(0x22FFFFFF)
                                        ),
                                        modifier = Modifier.weight(1f).height(34.dp).onFocusChanged { focused = it.isFocused }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "$dayNum",
                                                color = if (focused || isSel) Color.Black else TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvFocusButton(
                        label = "Ir a hoy",
                        icon = Icons.Default.Today,
                        onClick = { onSelectDate(today) },
                        containerColor = CianTech.copy(alpha = 0.25f),
                        contentColor = CianTech,
                        modifier = Modifier.weight(1f).focusRequester(todayBtnFocus)
                    )
                    TvFocusButton(
                        label = "Mañana",
                        icon = Icons.Default.Event,
                        onClick = { onSelectDate(today.plusDays(1)) },
                        containerColor = KynectiaLime,
                        contentColor = Color.Black,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvFocusButton(
    label: String,
    onClick: () -> Unit,
    containerColor: Color = DarkSurface,
    contentColor: Color = TextPrimary,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val fg = if (focused) Color.Black else contentColor
    Surface(
        onClick = onClick,
        color = if (focused) KynectiaLime else containerColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (focused) 2.5.dp else 1.dp, if (focused) Color.White else Color(0x33FFFFFF)),
        modifier = modifier.onFocusChanged { focused = it.isFocused }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvNutritionTodayContent(
    selectedDate: LocalDate,
    today: LocalDate,
    daily: TvNutritionDailyResponse?,
    quickFoods: List<TvFoodCatalogItem>,
    isLoading: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenCalendar: () -> Unit,
    onAddWater: (Int) -> Unit,
    onUndoWater: () -> Unit,
    onQuickAddFood: (TvFoodCatalogItem, String) -> Unit,
    onDeleteLog: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (isLoading && daily == null) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = CianTech)
        }
        return
    }
    val isFuture = selectedDate.isAfter(today)
    val goal = daily?.goal ?: TvNutritionGoalDto()
    val totals = daily?.totals ?: TvNutritionTotalsDto()
    val logs = daily?.logs ?: emptyList()
    val mealSlots = remember(goal.meal_slots) {
        val cleaned = goal.meal_slots.map { tvMealLabel(it) }.distinctBy { it.lowercase(Locale.ROOT) }
        if (cleaned.isNotEmpty()) cleaned else TV_DEFAULT_MEAL_SLOTS
    }
    var selectedMealSlot by remember(mealSlots) { mutableStateOf(tvDefaultMealType(mealSlots)) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Selector de fecha con calendario D-Pad (incluye fechas futuras)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TvFocusButton("◀", onClick = onPrevDay)
                TvFocusButton(
                    label = "${tvFormatDateEs(selectedDate, today)}${if (isFuture) " · PLAN" else ""}",
                    icon = Icons.Default.CalendarMonth,
                    onClick = onOpenCalendar,
                    containerColor = if (isFuture) KynectiaLime.copy(alpha = 0.22f) else DarkSurface,
                    contentColor = if (isFuture) KynectiaLime else CianTech,
                    modifier = Modifier.weight(1f)
                )
                TvFocusButton("▶", onClick = onNextDay)
            }
        }
        // Resumen calorías + macros
        item {
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CianTech.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val pct = if (goal.daily_calories > 0) (totals.calories / goal.daily_calories).toFloat().coerceIn(0f, 1f) else 0f
                    Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(Color(0x28FFFFFF), 0f, 360f, false, style = stroke)
                            drawArc(if (totals.calories > goal.daily_calories * 1.1) TvFatColor else KynectiaLime, -90f, pct * 360f, false, style = stroke)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${totals.calories.toInt()}", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text("/ ${goal.daily_calories}", color = TextSecondary, fontSize = 10.sp)
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TvMacroBar("Proteína", totals.protein_g, goal.protein_g, TvProteinColor, Icons.Default.Egg)
                        TvMacroBar("Carbohidratos", totals.carbs_g, goal.carbs_g, TvCarbsColor, Icons.Default.Grain)
                        TvMacroBar("Grasas", totals.fat_g, goal.fat_g, TvFatColor, Icons.Default.Opacity)
                    }
                }
            }
        }

        // Tarjeta de hidratación con botellita animada + botones rápidos D-Pad
        item {
            val waterRatio = if (goal.water_ml > 0) totals.water_ml.toFloat() / goal.water_ml else 0f
            val waterReached = totals.water_ml >= goal.water_ml && goal.water_ml > 0
            val waterRemaining = (goal.water_ml - totals.water_ml).coerceAtLeast(0)
            val waterAccent = if (waterReached) Color(0xFF2DD4BF) else TvWaterColor
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, waterAccent.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TvAnimatedWaterBottle(
                        progress = waterRatio.coerceIn(0f, 1f),
                        isGoalReached = waterReached,
                        modifier = Modifier
                            .width(68.dp)
                            .height(108.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.WaterDrop, contentDescription = null, tint = waterAccent, modifier = Modifier.size(16.dp))
                            Text("Hidratación", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            text = "${totals.water_ml} / ${goal.water_ml} ml",
                            color = waterAccent,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (waterReached) "¡Meta de hidratación alcanzada!" else "Te faltan $waterRemaining ml para tu meta",
                            color = if (waterReached) Color(0xFF34D399) else TextSecondary,
                            fontSize = 11.sp
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvFocusButton(
                                "+250 ml",
                                { onAddWater(250) },
                                icon = Icons.Default.LocalDrink,
                                containerColor = waterAccent.copy(alpha = 0.22f),
                                contentColor = waterAccent,
                                modifier = Modifier.weight(1f)
                            )
                            TvFocusButton(
                                "+500 ml",
                                { onAddWater(500) },
                                icon = Icons.Default.WaterDrop,
                                containerColor = waterAccent.copy(alpha = 0.22f),
                                contentColor = waterAccent,
                                modifier = Modifier.weight(1f)
                            )
                            if (daily?.water_logs?.isNotEmpty() == true) {
                                TvFocusButton(
                                    "Quitar",
                                    onUndoWater,
                                    icon = Icons.AutoMirrored.Filled.Undo,
                                    containerColor = Color(0x33EF4444),
                                    contentColor = Color(0xFFFCA5A5),
                                    modifier = Modifier.weight(0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Alimentos rápidos con selector de comida (3, 4, 5, ..., n)
        if (quickFoods.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Agregar rápido en (${mealSlots.size} comidas al día)", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(mealSlots) { slot ->
                            val isSelected = selectedMealSlot.equals(slot, ignoreCase = true)
                            TvFocusButton(
                                label = slot,
                                onClick = { selectedMealSlot = slot },
                                containerColor = if (isSelected) CianTech else DarkSurface,
                                contentColor = if (isSelected) Color.Black else TextSecondary
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickFoods) { item ->
                            TvFocusButton(
                                label = "+ ${item.name} (${item.calories.toInt()})",
                                onClick = { onQuickAddFood(item, selectedMealSlot) },
                                containerColor = DarkSurface
                            )
                        }
                    }
                }
            }
        }

        // Registros de hoy
        item {
            Text("Comidas de hoy (${logs.size})", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (logs.isEmpty()) {
            item {
                Text(
                    "Aún no hay comidas registradas hoy. Usa tu móvil (o Foto IA Gemini) o un botón rápido arriba.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${log.food_name}${if (log.source.startsWith("ai")) " [IA]" else ""}",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${tvMealLabel(log.meal_type)} · ${log.calories.toInt()} kcal · P ${tvFmt(log.protein_g)}g · C ${tvFmt(log.carbs_g)}g · G ${tvFmt(log.fat_g)}g",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                        TvFocusButton(
                            label = "Quitar",
                            onClick = { onDeleteLog(log.id) },
                            containerColor = Color(0x33EF4444),
                            contentColor = Color(0xFFFCA5A5)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvAnimatedWaterBottle(
    progress: Float,
    isGoalReached: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedFill by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = 75f
        ),
        label = "tv_water_fill"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "tv_water_waves")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tv_wave_phase"
    )
    val bubbleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tv_bubble_rise"
    )

    val displayPct = (animatedFill * 100f).toInt().coerceIn(0, 100)
    val backWaveColor = if (isGoalReached) Color(0xFF0D9488) else Color(0xFF0284C7)
    val frontTopColor = if (isGoalReached) Color(0xFF5EEAD4) else Color(0xFF38BDF8)
    val frontBottomColor = if (isGoalReached) Color(0xFF0F766E) else Color(0xFF0369A1)
    val rimColor = if (isGoalReached) Color(0xFF5EEAD4) else TvWaterColor

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val capW = w * 0.40f
            val capH = h * 0.085f
            val capLeft = (w - capW) / 2f
            val capTop = h * 0.02f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(rimColor.copy(alpha = 0.95f), backWaveColor.copy(alpha = 0.95f)),
                    startY = capTop,
                    endY = capTop + capH
                ),
                topLeft = Offset(capLeft, capTop),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capH * 0.42f, capH * 0.42f)
            )
            val collarW = w * 0.46f
            val collarH = h * 0.03f
            drawRoundRect(
                color = Color(0x55FFFFFF),
                topLeft = Offset((w - collarW) / 2f, capTop + capH + h * 0.01f),
                size = Size(collarW, collarH),
                cornerRadius = CornerRadius(collarH * 0.5f, collarH * 0.5f)
            )

            val neckLeft = w * 0.31f
            val neckRight = w * 0.69f
            val neckTop = h * 0.145f
            val shoulderBottom = h * 0.275f
            val bodyLeft = w * 0.12f
            val bodyRight = w * 0.88f
            val bodyBottom = h * 0.97f
            val corner = w * 0.16f

            val bottlePath = Path().apply {
                moveTo(neckLeft, neckTop)
                lineTo(neckRight, neckTop)
                lineTo(neckRight, h * 0.185f)
                cubicTo(neckRight, h * 0.225f, bodyRight, h * 0.23f, bodyRight, shoulderBottom)
                lineTo(bodyRight, bodyBottom - corner)
                quadraticTo(bodyRight, bodyBottom, bodyRight - corner, bodyBottom)
                lineTo(bodyLeft + corner, bodyBottom)
                quadraticTo(bodyLeft, bodyBottom, bodyLeft, bodyBottom - corner)
                lineTo(bodyLeft, shoulderBottom)
                cubicTo(bodyLeft, h * 0.23f, neckLeft, h * 0.225f, neckLeft, h * 0.185f)
                close()
            }

            drawPath(
                path = bottlePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0x26FFFFFF), Color(0x120EA5E9), Color(0x18FFFFFF)),
                    startX = bodyLeft,
                    endX = bodyRight
                )
            )

            val liquidTopLimit = neckTop + h * 0.02f
            val liquidHeight = (bodyBottom - liquidTopLimit) * animatedFill
            val surfaceY = bodyBottom - liquidHeight

            clipPath(bottlePath) {
                if (animatedFill > 0.005f) {
                    val amp = (h * 0.022f) * (if (animatedFill > 0.97f) 0.4f else 1f)
                    val step = 6f

                    val backPath = Path().apply {
                        moveTo(bodyLeft - 6f, bodyBottom + 6f)
                        var x = bodyLeft - 6f
                        while (x <= bodyRight + 6f) {
                            val relX = (x - bodyLeft) / (bodyRight - bodyLeft)
                            val y = surfaceY + kotlin.math.sin((relX * 2.0 * Math.PI) + wavePhase + 1.8).toFloat() * amp * 0.9f
                            lineTo(x, y)
                            x += step
                        }
                        lineTo(bodyRight + 6f, bodyBottom + 6f)
                        close()
                    }
                    drawPath(path = backPath, color = backWaveColor.copy(alpha = 0.72f))

                    val frontPath = Path().apply {
                        moveTo(bodyLeft - 6f, bodyBottom + 6f)
                        var x = bodyLeft - 6f
                        while (x <= bodyRight + 6f) {
                            val relX = (x - bodyLeft) / (bodyRight - bodyLeft)
                            val y = surfaceY + kotlin.math.sin((relX * 2.2 * Math.PI) - wavePhase).toFloat() * amp
                            lineTo(x, y)
                            x += step
                        }
                        lineTo(bodyRight + 6f, bodyBottom + 6f)
                        close()
                    }
                    drawPath(
                        path = frontPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(frontTopColor.copy(alpha = 0.95f), frontBottomColor.copy(alpha = 0.96f)),
                            startY = surfaceY - amp,
                            endY = bodyBottom
                        )
                    )

                    if (animatedFill > 0.12f) {
                        val bSpan = (bodyBottom - surfaceY).coerceAtLeast(10f)
                        val b1Y = bodyBottom - ((bubbleProgress * bSpan) % bSpan)
                        val b2Y = bodyBottom - ((((bubbleProgress + 0.45f) % 1f) * bSpan) % bSpan)
                        val b3Y = bodyBottom - ((((bubbleProgress + 0.76f) % 1f) * bSpan) % bSpan)
                        if (b1Y > surfaceY + amp) {
                            drawCircle(Color.White.copy(alpha = 0.36f), radius = w * 0.032f, center = Offset(bodyLeft + (bodyRight - bodyLeft) * 0.30f, b1Y))
                        }
                        if (b2Y > surfaceY + amp) {
                            drawCircle(Color.White.copy(alpha = 0.28f), radius = w * 0.022f, center = Offset(bodyLeft + (bodyRight - bodyLeft) * 0.68f, b2Y))
                        }
                        if (b3Y > surfaceY + amp) {
                            drawCircle(Color.White.copy(alpha = 0.22f), radius = w * 0.018f, center = Offset(bodyLeft + (bodyRight - bodyLeft) * 0.52f, b3Y))
                        }
                    }
                }

                val tickRight = bodyRight - w * 0.05f
                listOf(0.25f, 0.50f, 0.75f).forEach { frac ->
                    val ty = bodyBottom - (bodyBottom - shoulderBottom) * frac
                    drawLine(
                        color = Color.White.copy(alpha = 0.32f),
                        start = Offset(tickRight - (if (frac == 0.50f) w * 0.13f else w * 0.08f), ty),
                        end = Offset(tickRight, ty),
                        strokeWidth = 1.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.06f)),
                        startY = shoulderBottom,
                        endY = bodyBottom - corner * 0.6f
                    ),
                    topLeft = Offset(bodyLeft + w * 0.09f, shoulderBottom + h * 0.02f),
                    size = Size(w * 0.065f, (bodyBottom - shoulderBottom) * 0.78f),
                    cornerRadius = CornerRadius(w * 0.035f, w * 0.035f)
                )
            }

            drawPath(
                path = bottlePath,
                color = rimColor.copy(alpha = if (isGoalReached) 0.9f else 0.65f),
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
            )
        }

        Text(
            text = "$displayPct%",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 20.dp)
        )
    }
}

@Composable
private fun TvMacroBar(label: String, value: Double, goal: Double, color: Color, icon: ImageVector? = null, unit: String = "g") {
    val pct = if (goal > 0) (value / goal).toFloat().coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
                Text(label, color = TextSecondary, fontSize = 10.sp)
            }
            Text("${tvFmt(value)} / ${tvFmt(goal)} $unit", color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { pct },
            color = color,
            trackColor = Color(0x22FFFFFF),
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
        )
    }
}

@Composable
private fun TvNutritionStatsContent(
    range: String,
    stats: TvNutritionStatsResponse?,
    onSelectRange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvFocusButton("7 días", { onSelectRange("7d") }, containerColor = if (range == "7d") KynectiaLime else DarkSurface, contentColor = if (range == "7d") Color.Black else TextPrimary, modifier = Modifier.weight(1f))
            TvFocusButton("30 días", { onSelectRange("30d") }, containerColor = if (range == "30d") KynectiaLime else DarkSurface, contentColor = if (range == "30d") Color.Black else TextPrimary, modifier = Modifier.weight(1f))
        }
        val s = stats ?: run {
            Box(modifier = Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CianTech)
            }
            return@Column
        }
        val sum = s.summary
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvKpi("Días", "${sum.days_logged}/${s.days}", CianTech, Modifier.weight(1f))
            TvKpi("En meta", "${sum.days_on_target}", KynectiaLime, Modifier.weight(1f))
            TvKpi("Prom kcal", "${sum.avg_calories.toInt()}", TvCarbsColor, Modifier.weight(1f))
            TvKpi("Prom agua", "${sum.avg_water_ml}ml", TvWaterColor, Modifier.weight(1f))
        }
        Surface(color = DarkSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Calorías diarias vs meta (${s.goal.daily_calories} kcal)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                val vals = s.series.map { it.calories.toFloat() }
                val target = s.goal.daily_calories.toFloat()
                val maxVal = maxOf(target * 1.15f, vals.maxOrNull() ?: 0f, 100f)
                Canvas(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                    if (vals.isNotEmpty()) {
                        val slot = size.width / vals.size
                        val barW = (slot * 0.65f).coerceIn(3f, 28.dp.toPx())
                        vals.forEachIndexed { i, v ->
                            val bh = size.height * (v / maxVal).coerceIn(0f, 1f)
                            drawRect(
                                color = if (v > target * 1.12f) TvFatColor else KynectiaLime,
                                topLeft = Offset(i * slot + (slot - barW) / 2f, size.height - bh),
                                size = Size(barW, bh.coerceAtLeast(if (v > 0f) 3f else 0f))
                            )
                        }
                        val ty = size.height * (1f - (target / maxVal).coerceIn(0f, 1f))
                        drawLine(
                            color = CianTech,
                            start = Offset(0f, ty),
                            end = Offset(size.width, ty),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                        )
                    }
                }
            }
        }
        Surface(color = DarkSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Balance de macronutrientes", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (sum.days_logged == 0) {
                    Text("Sin registros en este período.", color = TextSecondary, fontSize = 12.sp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Canvas(modifier = Modifier.size(92.dp).padding(4.dp)) {
                            val st = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Butt)
                            val p = sum.protein_pct * 3.6f
                            val c = sum.carbs_pct * 3.6f
                            val f = (360f - p - c).coerceAtLeast(0f)
                            drawArc(TvProteinColor, -90f, p, false, style = st)
                            drawArc(TvCarbsColor, -90f + p, c, false, style = st)
                            drawArc(TvFatColor, -90f + p + c, f, false, style = st)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Proteína: ${sum.protein_pct}% (${tvFmt(sum.avg_protein_g)} g)", color = TvProteinColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Carbohidratos: ${sum.carbs_pct}% (${tvFmt(sum.avg_carbs_g)} g)", color = TvCarbsColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Grasas: ${sum.fat_pct}% (${tvFmt(sum.avg_fat_g)} g)", color = TvFatColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvKpi(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = DarkSurface, shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = TextSecondary, fontSize = 9.sp, maxLines = 1)
            Text(value, color = color, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@Composable
private fun TvNutritionGoalsContent(
    userId: Int,
    currentGoal: TvNutritionGoalDto,
    onFeedback: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var kcal by remember(currentGoal) { mutableIntStateOf(currentGoal.daily_calories) }
    var protein by remember(currentGoal) { mutableIntStateOf(currentGoal.protein_g.toInt()) }
    var carbs by remember(currentGoal) { mutableIntStateOf(currentGoal.carbs_g.toInt()) }
    var fat by remember(currentGoal) { mutableIntStateOf(currentGoal.fat_g.toInt()) }
    var water by remember(currentGoal) { mutableIntStateOf(currentGoal.water_ml) }
    var mealsCount by remember(currentGoal) { mutableIntStateOf(currentGoal.meal_slots.size.coerceIn(1, 12)) }
    var selectedFormula by remember(currentGoal) { mutableStateOf(currentGoal.calc_formula.ifBlank { "mifflin_st_jeor" }) }
    var busy by remember { mutableStateOf(false) }

    val formulaOptions = remember {
        listOf(
            "mifflin_st_jeor" to "Mifflin-St Jeor",
            "harris_benedict" to "Harris-Benedict 84",
            "harris_benedict_1919" to "Harris-Benedict 19",
            "katch_mcardle" to "Katch-McArdle"
        )
    }

    Column(modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(color = DarkSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fórmula de cálculo", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(formulaOptions) { (code, label) ->
                        val active = selectedFormula == code
                        TvFocusButton(
                            label = label,
                            onClick = { selectedFormula = code },
                            containerColor = if (active) CianTech else Color(0x22FFFFFF),
                            contentColor = if (active) Color.Black else TextPrimary
                        )
                    }
                }
            }
        }
        TvGoalStepper("Comidas al día", "$mealsCount comidas", { mealsCount = (mealsCount - 1).coerceAtLeast(1) }, { mealsCount = (mealsCount + 1).coerceAtMost(12) })
        TvGoalStepper("Calorías diarias", "$kcal kcal", { kcal = (kcal - 50).coerceAtLeast(1000) }, { kcal = (kcal + 50).coerceAtMost(6000) })
        TvGoalStepper("Proteína", "$protein g", { protein = (protein - 5).coerceAtLeast(30) }, { protein = (protein + 5).coerceAtMost(400) })
        TvGoalStepper("Carbohidratos", "$carbs g", { carbs = (carbs - 10).coerceAtLeast(20) }, { carbs = (carbs + 10).coerceAtMost(800) })
        TvGoalStepper("Grasas", "$fat g", { fat = (fat - 5).coerceAtLeast(20) }, { fat = (fat + 5).coerceAtMost(250) })
        TvGoalStepper("Agua", "$water ml", { water = (water - 250).coerceAtLeast(1000) }, { water = (water + 250).coerceAtMost(6000) })

        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvFocusButton(
                label = "Recalcular Auto",
                onClick = {
                    if (busy || userId <= 0) return@TvFocusButton
                    scope.launch {
                        busy = true
                        try {
                            val res = withContext(Dispatchers.IO) {
                                TvApiClient.getService().updateNutritionGoals(
                                    TvUpdateNutritionGoalsRequest(
                                        user_id = userId,
                                        recalculate = true,
                                        calc_formula = selectedFormula
                                    )
                                )
                            }
                            if (res.success) {
                                val fLabel = formulaOptions.firstOrNull { it.first == selectedFormula }?.second ?: "tu perfil"
                                onFeedback("Metas recalculadas ($fLabel)", false)
                            } else onFeedback("No se pudo recalcular", true)
                        } catch (_: Exception) { onFeedback("Error de red", true) }
                        finally { busy = false }
                    }
                },
                containerColor = CianTech.copy(alpha = 0.25f),
                contentColor = CianTech,
                modifier = Modifier.weight(1f)
            )
            TvFocusButton(
                label = "Guardar metas",
                onClick = {
                    if (busy || userId <= 0) return@TvFocusButton
                    scope.launch {
                        busy = true
                        try {
                            val res = withContext(Dispatchers.IO) {
                                TvApiClient.getService().updateNutritionGoals(
                                    TvUpdateNutritionGoalsRequest(
                                        user_id = userId,
                                        recalculate = false,
                                        daily_calories = kcal,
                                        protein_g = protein.toDouble(),
                                        carbs_g = carbs.toDouble(),
                                        fat_g = fat.toDouble(),
                                        water_ml = water,
                                        meal_slots = if (mealsCount == currentGoal.meal_slots.size && currentGoal.meal_slots.isNotEmpty()) {
                                            currentGoal.meal_slots
                                        } else {
                                            tvPresetMealSlots(mealsCount)
                                        },
                                        calc_formula = selectedFormula
                                    )
                                )
                            }
                            if (res.success) onFeedback("Metas guardadas", false)
                            else onFeedback("Error guardando metas", true)
                        } catch (_: Exception) { onFeedback("Error de red", true) }
                        finally { busy = false }
                    }
                },
                containerColor = KynectiaLime,
                contentColor = Color.Black,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TvGoalStepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Surface(color = DarkSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFocusButton("−", onMinus, containerColor = Color(0x22FFFFFF))
                Text(value, color = KynectiaLime, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.widthIn(min = 76.dp), textAlign = TextAlign.Center)
                TvFocusButton("+", onPlus, containerColor = Color(0x22FFFFFF))
            }
        }
    }
}
