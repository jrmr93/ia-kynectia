package com.kynectia.app.ui.nutrition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.*
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ProteinColor = Color(0xFF34D399)
private val CarbsColor = Color(0xFFFBBF24)
private val FatColor = Color(0xFFFB7185)
private val FiberColor = Color(0xFFA78BFA)
private val WaterColor = Color(0xFF38BDF8)

private val DEFAULT_MEAL_SLOTS = listOf("Desayuno", "Almuerzo", "Cena", "Snacks")

private fun normalizeMealLabel(raw: String): String {
    val clean = raw.trim()
    return when (clean.lowercase(Locale.ROOT)) {
        "breakfast" -> "Desayuno"
        "lunch" -> "Almuerzo"
        "dinner" -> "Cena"
        "snack", "snacks" -> "Snacks"
        else -> clean.ifBlank { "Comida 1" }
    }
}

private fun presetMealSlots(count: Int): List<String> = when (count) {
    3 -> listOf("Desayuno", "Almuerzo", "Cena")
    4 -> listOf("Desayuno", "Almuerzo", "Cena", "Snacks")
    5 -> listOf("Desayuno", "Media mañana", "Almuerzo", "Merienda", "Cena")
    6 -> listOf("Comida 1", "Comida 2", "Comida 3", "Comida 4", "Comida 5", "Comida 6")
    else -> (1..count.coerceIn(1, 20)).map { "Comida $it" }
}

private fun nextSuggestedMealName(existing: List<String>): String {
    var n = existing.size + 1
    val lowerSet = existing.map { it.lowercase(Locale.ROOT) }.toSet()
    while ("comida $n" in lowerSet) n++
    return "Comida $n"
}

private fun createTempMealPhotoFile(context: Context): File {
    val dir = File(context.cacheDir, "nutrition_photos").apply { if (!exists()) mkdirs() }
    return File(dir, "meal_${System.currentTimeMillis()}.jpg")
}

private fun copyUriToTempFile(context: Context, uri: Uri): File? {
    return try {
        val dir = File(context.cacheDir, "nutrition_photos").apply { if (!exists()) mkdirs() }
        val file = File(dir, "gallery_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(file).use { output ->
                input.copyTo(output)
            }
        } ?: return null
        if (file.length() > 0L) file else null
    } catch (_: Exception) {
        null
    }
}

private fun formatDateEs(date: LocalDate): String {
    val today = LocalDate.now(ZoneId.of("America/Guayaquil"))
    return when (date) {
        today -> "Hoy · ${date.format(DateTimeFormatter.ofPattern("d MMM", Locale("es", "ES")))}"
        today.minusDays(1) -> "Ayer · ${date.format(DateTimeFormatter.ofPattern("d MMM", Locale("es", "ES")))}"
        today.plusDays(1) -> "Mañana · ${date.format(DateTimeFormatter.ofPattern("d MMM", Locale("es", "ES")))}"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale("es", "ES")))
            .replaceFirstChar { it.uppercase() }
    }
}

private fun fmtNum(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

@Composable
fun NutritionScreen(
    repository: TrainingRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val refreshTrigger by TrainingRepository.nutritionRefreshTrigger.collectAsState()
    val allowNutrition = subscription.features.allowNutritionModule

    val userId = remember { repository.getSessionManager().getUserProfile().id }
    val api = remember { ApiClient.getService(context) }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Hoy, 1=Estadísticas, 2=Metas
    var selectedDate by remember { mutableStateOf(LocalDate.now(ZoneId.of("America/Guayaquil"))) }

    var daily by remember { mutableStateOf<NutritionDailyResponse?>(null) }
    var isLoadingDaily by remember { mutableStateOf(true) }
    var foods by remember { mutableStateOf<List<FoodCatalogItem>>(emptyList()) }
    var stats by remember { mutableStateOf<NutritionStatsResponse?>(null) }
    var statsRange by remember { mutableStateOf("7d") }
    var isLoadingStats by remember { mutableStateOf(false) }

    var feedbackMsg by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showCreateFoodDialog by remember { mutableStateOf(false) }
    var addDialogInitialMode by remember { mutableIntStateOf(0) } // 0=IA, 1=Catálogo, 2=Manual
    var addDialogMealType by remember { mutableStateOf("Almuerzo") }
    var pendingDeleteLog by remember { mutableStateOf<NutritionLogItem?>(null) }
    var showAddSlotDialog by remember { mutableStateOf(false) }
    var newSlotName by remember { mutableStateOf("") }
    var showDateCalendar by remember { mutableStateOf(false) }

    val configuredMealSlots = remember(daily?.goal?.meal_slots) {
        val raw = daily?.goal?.meal_slots.orEmpty().map { normalizeMealLabel(it) }.distinctBy { it.lowercase(Locale.ROOT) }
        if (raw.isNotEmpty()) raw else DEFAULT_MEAL_SLOTS
    }

    fun notify(msg: String, error: Boolean = false) {
        feedbackMsg = msg
        isErrorFeedback = error
    }

    fun loadDaily(date: LocalDate = selectedDate) {
        if (userId <= 0 || !allowNutrition) {
            isLoadingDaily = false
            return
        }
        scope.launch {
            isLoadingDaily = true
            try {
                val res = withContext(Dispatchers.IO) {
                    api.getNutritionDaily(userId = userId, date = date.toString())
                }
                if (res.success && res.data != null) {
                    daily = res.data
                } else {
                    notify(res.message.orEmpty().ifBlank { "No se pudo cargar tu alimentación." }, error = true)
                }
            } catch (e: Exception) {
                notify("Sin conexión para cargar alimentación.", error = true)
            } finally {
                isLoadingDaily = false
            }
        }
    }

    fun loadFoods() {
        if (userId <= 0 || !allowNutrition) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { api.getNutritionFoods(userId) }
                if (res.success && res.data != null) foods = res.data
            } catch (_: Exception) {}
        }
    }

    fun loadStats(range: String = statsRange) {
        if (userId <= 0 || !allowNutrition) return
        scope.launch {
            isLoadingStats = true
            try {
                val res = withContext(Dispatchers.IO) { api.getNutritionStats(userId, range) }
                if (res.success && res.data != null) stats = res.data
            } catch (_: Exception) {
                notify("No se pudieron cargar las estadísticas.", error = true)
            } finally {
                isLoadingStats = false
            }
        }
    }

    fun addWater(amountMl: Int) {
        if (userId <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    api.addNutritionWater(
                        AddNutritionWaterRequest(
                            user_id = userId,
                            log_date = selectedDate.toString(),
                            amount_ml = amountMl
                        )
                    )
                }
                if (res.success) {
                    TrainingRepository.bumpNutritionRefresh()
                    notify("+$amountMl ml de agua registrados")
                    loadDaily(selectedDate)
                    if (activeTab == 1) loadStats(statsRange)
                } else {
                    notify(res.message.orEmpty().ifBlank { "No se pudo registrar el agua." }, error = true)
                }
            } catch (_: Exception) {
                notify("Error de conexión registrando agua.", error = true)
            }
        }
    }

    fun undoLastWater() {
        val last = daily?.water_logs?.firstOrNull() ?: return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { api.deleteNutritionWater(last.id, userId) }
                if (res.success) {
                    TrainingRepository.bumpNutritionRefresh()
                    notify("Se quitó el último registro (${last.amount_ml} ml)")
                    loadDaily(selectedDate)
                }
            } catch (_: Exception) {}
        }
    }

    fun updateMealSlots(nextSlots: List<String>, message: String) {
        val cleaned = nextSlots.map { normalizeMealLabel(it) }.distinctBy { it.lowercase(Locale.ROOT) }.take(20)
        if (cleaned.isEmpty() || userId <= 0) return
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    api.updateNutritionGoals(
                        UpdateNutritionGoalsRequest(
                            user_id = userId,
                            meal_slots = cleaned
                        )
                    )
                }
                if (res.success) {
                    TrainingRepository.bumpNutritionRefresh()
                    notify(message)
                    loadDaily(selectedDate)
                } else {
                    notify(res.message.orEmpty().ifBlank { "No se pudieron actualizar las comidas." }, error = true)
                }
            } catch (_: Exception) {
                notify("Error de conexión actualizando comidas.", error = true)
            }
        }
    }

    LaunchedEffect(userId, allowNutrition, selectedDate) {
        loadDaily(selectedDate)
    }
    LaunchedEffect(userId, allowNutrition) {
        loadFoods()
    }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0L) {
            loadDaily(selectedDate)
            if (activeTab == 1) loadStats(statsRange)
        }
    }
    LaunchedEffect(activeTab, statsRange, allowNutrition) {
        if (activeTab == 1 && allowNutrition) loadStats(statsRange)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Encabezado
        // Encabezado limpio (logo + nombre completo sin recortes)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KynectiaBrandLogo(size = 28.dp, showText = true, horizontal = true)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "ALIMENTACIÓN",
                fontFamily = Exo2,
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                color = CianTech,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false
            )
        }

        // Acciones rápidas de registro a ancho completo
        if (allowNutrition) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        addDialogInitialMode = 0
                        addDialogMealType = defaultMealTypeNow(configuredMealSlots)
                        showAddDialog = true
                    },
                    color = CianTech.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = CianTech, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Foto IA", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(
                    onClick = {
                        addDialogInitialMode = 1
                        addDialogMealType = defaultMealTypeNow(configuredMealSlots)
                        showAddDialog = true
                    },
                    color = KynectiaLime,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Comida", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(
                    onClick = { showCreateFoodDialog = true },
                    color = DarkSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.65f)),
                    modifier = Modifier.weight(1.05f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Fastfood, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Alimento", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Bloqueo por plan
        if (!allowNutrition) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0x55FBBF24)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(40.dp))
                        Text("Módulo bloqueado por tu plan", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Text(
                            text = "Tu plan actual (${subscription.planName}) no incluye el módulo de Alimentación, seguimiento de calorías/macros ni estimación por foto con Gemini IA.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            return@Column
        }

        // Mensaje temporal
        feedbackMsg?.let { msg ->
            Surface(
                color = if (isErrorFeedback) Color(0x33EF4444) else Color(0x2834D399),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (isErrorFeedback) Color(0x88EF4444) else Color(0x7734D399)),
                modifier = Modifier.fillMaxWidth().clickable { feedbackMsg = null }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Close, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Pestañas con iconos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkSurface, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                "Hoy" to Icons.Default.RestaurantMenu,
                "Estadísticas" to Icons.Default.BarChart,
                "Metas" to Icons.Default.Tune
            ).forEachIndexed { idx, (title, icon) ->
                val selected = activeTab == idx
                Surface(
                    onClick = { activeTab = idx },
                    color = if (selected) CianTech else Color.Transparent,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) Color.Black else TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = title,
                            color = if (selected) Color.Black else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        when (activeTab) {
            0 -> NutritionTodayTab(
                date = selectedDate,
                daily = daily,
                mealSlots = configuredMealSlots,
                isLoading = isLoadingDaily,
                onPrevDay = { selectedDate = selectedDate.minusDays(1) },
                onNextDay = { selectedDate = selectedDate.plusDays(1) },
                onOpenCalendar = { showDateCalendar = true },
                onAddWater = { addWater(it) },
                onUndoWater = { undoLastWater() },
                onAddMeal = { mealType, mode ->
                    addDialogMealType = mealType
                    addDialogInitialMode = mode
                    showAddDialog = true
                },
                onOpenAddSlot = {
                    newSlotName = nextSuggestedMealName(configuredMealSlots)
                    showAddSlotDialog = true
                },
                onRemoveEmptySlot = { slot ->
                    if (configuredMealSlots.size > 1) {
                        updateMealSlots(
                            configuredMealSlots.filterNot { it.equals(slot, ignoreCase = true) },
                            "Se quitó \"$slot\" del día"
                        )
                    }
                },
                onDeleteLog = { pendingDeleteLog = it },
                modifier = Modifier.weight(1f)
            )

            1 -> NutritionStatsTab(
                range = statsRange,
                stats = stats,
                isLoading = isLoadingStats,
                onSelectRange = { statsRange = it },
                modifier = Modifier.weight(1f)
            )

            2 -> NutritionGoalsAndFoodsTab(
                userId = userId,
                currentGoal = daily?.goal ?: NutritionGoalDto(),
                customFoodsCount = foods.count { it.owner_user_id != null },
                totalFoodsCount = foods.size,
                api = api,
                onUpdated = { msg, err ->
                    notify(msg, err)
                    if (!err) {
                        TrainingRepository.bumpNutritionRefresh()
                        loadDaily(selectedDate)
                        loadFoods()
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showAddDialog) {
        AddMealDialog(
            userId = userId,
            dateIso = selectedDate.toString(),
            initialMode = addDialogInitialMode,
            initialMealType = addDialogMealType,
            mealSlots = configuredMealSlots,
            foods = foods,
            api = api,
            onDismiss = { showAddDialog = false },
            onSaved = { usedMealSlot ->
                showAddDialog = false
                val exists = configuredMealSlots.any { it.equals(usedMealSlot, ignoreCase = true) }
                if (!exists && usedMealSlot.isNotBlank()) {
                    updateMealSlots(configuredMealSlots + usedMealSlot, "Comida registrada en \"$usedMealSlot\"")
                } else {
                    TrainingRepository.bumpNutritionRefresh()
                    notify("Comida registrada correctamente")
                    loadDaily(selectedDate)
                }
                loadFoods()
                if (activeTab == 1) loadStats(statsRange)
            }
        )
    }

    if (showCreateFoodDialog) {
        CreateCustomFoodDialog(
            userId = userId,
            totalFoodsCount = foods.size,
            customFoodsCount = foods.count { it.owner_user_id != null },
            api = api,
            onDismiss = { showCreateFoodDialog = false },
            onCreated = { msg, err ->
                if (!err) {
                    showCreateFoodDialog = false
                    TrainingRepository.bumpNutritionRefresh()
                    loadFoods()
                }
                notify(msg, err)
            }
        )
    }

    if (showDateCalendar) {
        NutritionCalendarDialog(
            selectedDate = selectedDate,
            onDismiss = { showDateCalendar = false },
            onSelectDate = { d ->
                selectedDate = d
                showDateCalendar = false
            }
        )
    }

    if (showAddSlotDialog) {
        AlertDialog(
            onDismissRequest = { showAddSlotDialog = false },
            containerColor = DarkSurface,
            title = { Text("Añadir nueva comida", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Puedes organizar 3, 4, 5 o todas las comidas que necesites en el día.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = newSlotName,
                        onValueChange = { newSlotName = it },
                        label = { Text("Nombre (ej. Pre-entreno, Comida 5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Media mañana", "Pre-entreno", "Post-entreno", "Merienda", "Colación nocturna").forEach { suggestion ->
                            FilterChip(
                                selected = newSlotName.equals(suggestion, ignoreCase = true),
                                onClick = { newSlotName = suggestion },
                                label = { Text(suggestion, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = newSlotName.trim().isNotEmpty(),
                    onClick = {
                        val label = newSlotName.trim().take(60)
                        showAddSlotDialog = false
                        updateMealSlots(configuredMealSlots + label, "Se agregó \"$label\" a tu día")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime)
                ) { Text("Añadir", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddSlotDialog = false }) { Text("Cancelar", color = TextSecondary) }
            }
        )
    }

    pendingDeleteLog?.let { log ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLog = null },
            containerColor = DarkSurface,
            title = { Text("Eliminar registro", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("¿Eliminar \"${log.food_name}\" (${fmtNum(log.calories)} kcal)?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteLog = null
                        scope.launch {
                            try {
                                val res = withContext(Dispatchers.IO) { api.deleteNutritionLog(log.id, userId) }
                                if (res.success) {
                                    TrainingRepository.bumpNutritionRefresh()
                                    notify("Registro eliminado")
                                    loadDaily(selectedDate)
                                } else {
                                    notify(res.message.orEmpty().ifBlank { "No se pudo eliminar." }, error = true)
                                }
                            } catch (_: Exception) {
                                notify("Error eliminando comida.", error = true)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) { Text("Eliminar", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteLog = null }) { Text("Cancelar", color = TextSecondary) }
            }
        )
    }
}

private fun mealSlotIcon(title: String): ImageVector {
    val l = title.lowercase(Locale.ROOT)
    return when {
        l.contains("desayuno") -> Icons.Default.FreeBreakfast
        l.contains("media") || l.contains("snack") || l.contains("colaci") || l.contains("merienda") -> Icons.Default.BakeryDining
        l.contains("pre") -> Icons.Default.Bolt
        l.contains("post") -> Icons.Default.FitnessCenter
        l.contains("almuerzo") -> Icons.Default.LunchDining
        l.contains("cena") -> Icons.Default.DinnerDining
        else -> Icons.Default.Restaurant
    }
}

private fun defaultMealTypeNow(slots: List<String>): String {
    if (slots.isEmpty()) return "Almuerzo"
    val hour = java.time.LocalTime.now(ZoneId.of("America/Guayaquil")).hour
    val preferred = when {
        hour in 5..10 -> listOf("desayuno", "comida 1")
        hour in 11..15 -> listOf("almuerzo", "comida 2", "comida 3")
        hour in 18..22 -> listOf("cena", "comida 4", "comida 5")
        else -> listOf("snack", "merienda", "media mañana")
    }
    slots.firstOrNull { slot -> preferred.any { slot.lowercase(Locale.ROOT).contains(it) } }?.let { return it }
    val idx = ((hour - 6).coerceAtLeast(0) * slots.size / 17).coerceIn(0, slots.lastIndex)
    return slots[idx]
}

@Composable
private fun NutritionTodayTab(
    date: LocalDate,
    daily: NutritionDailyResponse?,
    mealSlots: List<String>,
    isLoading: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenCalendar: () -> Unit,
    onAddWater: (Int) -> Unit,
    onUndoWater: () -> Unit,
    onAddMeal: (String, Int) -> Unit,
    onOpenAddSlot: () -> Unit,
    onRemoveEmptySlot: (String) -> Unit,
    onDeleteLog: (NutritionLogItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val today = LocalDate.now(ZoneId.of("America/Guayaquil"))
    val goal = daily?.goal ?: NutritionGoalDto()
    val totals = daily?.totals ?: NutritionTotalsDto()
    val logs = daily?.logs ?: emptyList()

    val displayedMeals = remember(mealSlots, logs) {
        val result = mealSlots.toMutableList()
        val seen = result.map { it.lowercase(Locale.ROOT) }.toMutableSet()
        logs.forEach { log ->
            val label = normalizeMealLabel(log.meal_type)
            if (seen.add(label.lowercase(Locale.ROOT))) {
                result.add(label)
            }
        }
        result
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 18.dp)
    ) {
        // Selector de fecha interactivo con calendario (pasado, hoy y fechas futuras)
        item {
            val isFuture = date.isAfter(today)
            Surface(
                color = DarkSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (isFuture) KynectiaLime.copy(alpha = 0.45f) else Color(0x22FFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onPrevDay) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Anterior", tint = TextPrimary)
                    }
                    Surface(
                        onClick = onOpenCalendar,
                        color = Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Default.CalendarMonth,
                                contentDescription = "Abrir calendario",
                                tint = if (isFuture) KynectiaLime else CianTech,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = formatDateEs(date),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isFuture) {
                                Spacer(Modifier.width(6.dp))
                                Surface(color = KynectiaLime.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        text = "PLAN",
                                        color = KynectiaLime,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onNextDay) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Siguiente",
                            tint = TextPrimary
                        )
                    }
                }
            }
        }

        if (isLoading && daily == null) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CianTech)
                }
            }
        } else {
            // Anillo de calorías y macronutrientes
            item {
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0x3300E5FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CalorieRing(
                                consumed = totals.calories,
                                goal = goal.daily_calories.toDouble(),
                                sizeDp = 112
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val remaining = goal.daily_calories - totals.calories
                                Text(
                                    text = if (remaining >= 0) "${remaining.toInt()} kcal restantes" else "${(-remaining).toInt()} kcal sobre meta",
                                    color = if (remaining >= 0) KynectiaLime else FatColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Meta diaria: ${goal.daily_calories} kcal${if (goal.is_auto_calculated) " (Auto)" else ""}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                                MacroProgressBar("Proteína", totals.protein_g, goal.protein_g, ProteinColor, Icons.Default.Egg)
                                MacroProgressBar("Carbohidratos", totals.carbs_g, goal.carbs_g, CarbsColor, Icons.Default.Grain)
                                MacroProgressBar("Grasas", totals.fat_g, goal.fat_g, FatColor, Icons.Default.Opacity)
                                MacroProgressBar("Fibra", totals.fiber_g, goal.fiber_g, FiberColor, Icons.Default.Eco)
                            }
                        }
                    }
                }
            }

            // Hidratación rápida con botellita animada
            item {
                val rawRatio = if (goal.water_ml > 0) totals.water_ml.toFloat() / goal.water_ml else 0f
                val isGoalReached = totals.water_ml >= goal.water_ml && goal.water_ml > 0
                val remainingMl = (goal.water_ml - totals.water_ml).coerceAtLeast(0)
                val accentColor = if (isGoalReached) Color(0xFF2DD4BF) else WaterColor
                Surface(
                    color = DarkSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AnimatedWaterBottle(
                            progress = rawRatio.coerceIn(0f, 1f),
                            isGoalReached = isGoalReached,
                            modifier = Modifier
                                .width(78.dp)
                                .height(126.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Default.WaterDrop,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        "Hidratación",
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                if ((daily?.water_logs?.isNotEmpty()) == true) {
                                    Surface(
                                        onClick = onUndoWater,
                                        color = Color(0x20FFFFFF),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.Undo,
                                                contentDescription = "Deshacer",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text("Deshacer", color = TextSecondary, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${totals.water_ml} / ${goal.water_ml} ml",
                                    color = accentColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (isGoalReached) "¡Meta de hidratación alcanzada!" else "Te faltan $remainingMl ml para tu meta",
                                    color = if (isGoalReached) Color(0xFF34D399) else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isGoalReached) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(250 to "+250", 500 to "+500", 1000 to "+1 L").forEach { (ml, lbl) ->
                                    Surface(
                                        onClick = { onAddWater(ml) },
                                        color = accentColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (ml < 1000) "$lbl ml" else lbl,
                                            color = accentColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Comidas dinámicas (3, 4, 5, ..., n comidas)
            displayedMeals.forEach { mealTitle ->
                val groupLogs = logs.filter { normalizeMealLabel(it.meal_type).equals(mealTitle, ignoreCase = true) }
                val groupKcal = groupLogs.sumOf { it.calories }
                val isConfiguredSlot = mealSlots.any { it.equals(mealTitle, ignoreCase = true) }
                item(key = "meal_${mealTitle.lowercase(Locale.ROOT)}") {
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x1EFFFFFF)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        color = KynectiaLime.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(mealSlotIcon(mealTitle), contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Column {
                                        Text(mealTitle, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(
                                            text = if (groupLogs.isEmpty()) "Sin registros" else "${groupKcal.toInt()} kcal · ${groupLogs.size} ${if (groupLogs.size == 1) "item" else "items"}",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (groupLogs.isEmpty() && isConfiguredSlot && mealSlots.size > 1) {
                                        IconButton(
                                            onClick = { onRemoveEmptySlot(mealTitle) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Quitar comida", tint = TextSecondary.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(
                                        onClick = { onAddMeal(mealTitle, 0) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = "IA Gemini", tint = CianTech, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onAddMeal(mealTitle, 1) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Agregar", tint = KynectiaLime, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                            groupLogs.forEach { item ->
                                val photoUrl = item.photo_url?.let { ApiClient.resolveMediaUrl(context, it) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0x18FFFFFF), RoundedCornerShape(10.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!photoUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = photoUrl,
                                            contentDescription = item.food_name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text(
                                                text = item.food_name,
                                                color = TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (item.source == "ai_photo" || item.source == "ai_text") {
                                                Surface(
                                                    color = CianTech.copy(alpha = 0.2f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = "IA",
                                                        color = CianTech,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${fmtNum(item.quantity)} ${item.unit} · P ${fmtNum(item.protein_g)}g · C ${fmtNum(item.carbs_g)}g · G ${fmtNum(item.fat_g)}g",
                                            color = TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Text(
                                        text = "${item.calories.toInt()}\nkcal",
                                        color = KynectiaLime,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.End,
                                        lineHeight = 13.sp
                                    )
                                    IconButton(
                                        onClick = { onDeleteLog(item) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Botón para añadir una comida extra (5, 6, ..., n comidas)
            item(key = "add_new_meal_slot") {
                OutlinedButton(
                    onClick = onOpenAddSlot,
                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Añadir otra comida al día (${displayedMeals.size} actuales)",
                        color = CianTech,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun NutritionCalendarDialog(
    selectedDate: LocalDate,
    onDismiss: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val today = remember { LocalDate.now(ZoneId.of("America/Guayaquil")) }
    var displayedMonth by remember { mutableStateOf(java.time.YearMonth.from(selectedDate)) }
    val monthNames = remember {
        listOf(
            "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
            "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
        )
    }
    val dayHeaders = remember { listOf("L", "M", "X", "J", "V", "S", "D") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 390.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                        Text("Elegir fecha", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }
                Text(
                    text = "Consulta días anteriores o selecciona una fecha futura para programar tus comidas.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { displayedMonth = displayedMonth.minusMonths(1) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Mes anterior", tint = TextPrimary)
                    }
                    Text(
                        text = "${monthNames[displayedMonth.monthValue - 1]} ${displayedMonth.year}",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { displayedMonth = displayedMonth.plusMonths(1) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Mes siguiente", tint = TextPrimary)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    dayHeaders.forEach { d ->
                        Text(
                            text = d,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                val firstDay = displayedMonth.atDay(1)
                val offset = firstDay.dayOfWeek.value - 1
                val daysInMonth = displayedMonth.lengthOfMonth()
                val totalCells = offset + daysInMonth
                val rows = (totalCells + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (c in 0 until 7) {
                                val cellIdx = r * 7 + c
                                val dayNum = cellIdx - offset + 1
                                if (dayNum < 1 || dayNum > daysInMonth) {
                                    Spacer(modifier = Modifier.weight(1f).height(38.dp))
                                } else {
                                    val cellDate = displayedMonth.atDay(dayNum)
                                    val isSel = cellDate == selectedDate
                                    val isToday = cellDate == today
                                    val isFuture = cellDate.isAfter(today)
                                    Surface(
                                        onClick = { onSelectDate(cellDate) },
                                        color = when {
                                            isSel -> KynectiaLime
                                            isToday -> CianTech.copy(alpha = 0.2f)
                                            else -> DarkSurface
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            when {
                                                isSel -> KynectiaLime
                                                isToday -> CianTech
                                                isFuture -> KynectiaLime.copy(alpha = 0.22f)
                                                else -> Color(0x18FFFFFF)
                                            }
                                        ),
                                        modifier = Modifier.weight(1f).height(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "$dayNum",
                                                color = if (isSel) Color.Black else if (isToday) CianTech else TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSel || isToday) FontWeight.ExtraBold else FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSelectDate(today) },
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.7f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Ir a hoy", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSelectDate(today.plusDays(1)) },
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Mañana", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedWaterBottle(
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
        label = "water_fill"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "water_waves")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val bubbleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bubble_rise"
    )

    val displayPct = (animatedFill * 100f).toInt().coerceIn(0, 100)
    val backWaveColor = if (isGoalReached) Color(0xFF0D9488) else Color(0xFF0284C7)
    val frontTopColor = if (isGoalReached) Color(0xFF5EEAD4) else Color(0xFF38BDF8)
    val frontBottomColor = if (isGoalReached) Color(0xFF0F766E) else Color(0xFF0369A1)
    val rimColor = if (isGoalReached) Color(0xFF5EEAD4) else WaterColor

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Tapa deportiva superior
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
            // Detalle anillo del cuello
            val collarW = w * 0.46f
            val collarH = h * 0.03f
            drawRoundRect(
                color = Color(0x55FFFFFF),
                topLeft = Offset((w - collarW) / 2f, capTop + capH + h * 0.01f),
                size = Size(collarW, collarH),
                cornerRadius = CornerRadius(collarH * 0.5f, collarH * 0.5f)
            )

            // Silueta de la botella deportiva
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

            // Fondo translúcido del cristal
            drawPath(
                path = bottlePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0x26FFFFFF), Color(0x120EA5E9), Color(0x18FFFFFF)),
                    startX = bodyLeft,
                    endX = bodyRight
                )
            )

            // Contenido líquido recortado a la forma de la botella
            val liquidTopLimit = neckTop + h * 0.02f
            val liquidHeight = (bodyBottom - liquidTopLimit) * animatedFill
            val surfaceY = bodyBottom - liquidHeight

            clipPath(bottlePath) {
                if (animatedFill > 0.005f) {
                    val amp = (h * 0.022f) * (if (animatedFill > 0.97f) 0.4f else 1f)
                    val step = 6f

                    // Ola trasera (más profunda, desfasada)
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

                    // Ola frontal (gradiente luminoso)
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

                    // Burbujas ascendentes sutiles cuando hay agua suficiente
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

                // Marcas sutiles de medición (25%, 50%, 75%)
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

                // Reflejo de cristal vertical izquierdo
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

            // Contorno nítido de la botella
            drawPath(
                path = bottlePath,
                color = rimColor.copy(alpha = if (isGoalReached) 0.9f else 0.65f),
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
            )
        }

        // Porcentaje centrado sobre el cuerpo de la botella
        Text(
            text = "$displayPct%",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 24.dp)
        )
    }
}

@Composable
private fun CalorieRing(consumed: Double, goal: Double, sizeDp: Int) {
    val pct = if (goal > 0) (consumed / goal).toFloat().coerceIn(0f, 1.35f) else 0f
    val ringColor = when {
        pct > 1.12f -> FatColor
        pct >= 0.85f -> KynectiaLime
        else -> CianTech
    }
    Box(modifier = Modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = Color(0x26FFFFFF),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = (pct.coerceAtMost(1f) * 360f),
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${consumed.toInt()}",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text("kcal", color = TextSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun MacroProgressBar(label: String, value: Double, goal: Double, color: Color, icon: ImageVector? = null) {
    val pct = if (goal > 0) (value / goal).toFloat().coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(11.dp))
                Text(label, color = TextSecondary, fontSize = 10.sp)
            }
            Text("${fmtNum(value)} / ${fmtNum(goal)} g", color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { pct },
            color = color,
            trackColor = Color(0x1FFFFFFF),
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp))
        )
    }
}

@Composable
private fun NutritionStatsTab(
    range: String,
    stats: NutritionStatsResponse?,
    isLoading: Boolean,
    onSelectRange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("7d" to "7 días", "30d" to "30 días", "90d" to "90 días").forEach { (key, label) ->
                val sel = range == key
                Surface(
                    onClick = { onSelectRange(key) },
                    color = if (sel) KynectiaLime else DarkSurface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, if (sel) KynectiaLime else Color(0x33FFFFFF)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = label,
                        color = if (sel) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }

        if (isLoading && stats == null) {
            Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CianTech)
            }
            return@Column
        }

        val s = stats ?: return@Column
        val sum = s.summary

        // KPIs
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiCard("Días con registro", "${sum.days_logged}/${s.days}", CianTech, Modifier.weight(1f))
            KpiCard("Días en meta", "${sum.days_on_target}", KynectiaLime, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiCard("Prom. calorías", "${sum.avg_calories.toInt()} kcal", CarbsColor, Modifier.weight(1f))
            KpiCard("Prom. agua", "${sum.avg_water_ml} ml", WaterColor, Modifier.weight(1f))
        }

        // Gráfico de calorías vs meta
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0x22FFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Calorías diarias vs meta (${s.goal.daily_calories} kcal)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                BarsChartCanvas(
                    values = s.series.map { it.calories.toFloat() },
                    target = s.goal.daily_calories.toFloat(),
                    barColor = KynectiaLime,
                    overTargetColor = FatColor,
                    heightDp = 150
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(s.series.firstOrNull()?.date?.takeLast(5) ?: "", color = TextSecondary, fontSize = 10.sp)
                    Text("Meta punteada", color = CianTech, fontSize = 10.sp)
                    Text(s.series.lastOrNull()?.date?.takeLast(5) ?: "", color = TextSecondary, fontSize = 10.sp)
                }
            }
        }

        // Distribución de macros (Dona)
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0x22FFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Distribución promedio de macronutrientes", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (sum.days_logged == 0) {
                    Text("Registra comidas para ver tu balance de proteína, carbohidratos y grasas.", color = TextSecondary, fontSize = 12.sp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        MacroDonutCanvas(sum.protein_pct, sum.carbs_pct, sum.fat_pct, 108)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MacroLegend("Proteína", "${sum.protein_pct}% (${fmtNum(sum.avg_protein_g)} g)", ProteinColor)
                            MacroLegend("Carbohidratos", "${sum.carbs_pct}% (${fmtNum(sum.avg_carbs_g)} g)", CarbsColor)
                            MacroLegend("Grasas", "${sum.fat_pct}% (${fmtNum(sum.avg_fat_g)} g)", FatColor)
                        }
                    }
                }
            }
        }

        // Tendencia de hidratación
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WaterColor.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hidratación diaria (meta ${s.goal.water_ml} ml)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                BarsChartCanvas(
                    values = s.series.map { it.water_ml.toFloat() },
                    target = s.goal.water_ml.toFloat(),
                    barColor = WaterColor,
                    overTargetColor = WaterColor,
                    heightDp = 115
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun KpiCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = TextSecondary, fontSize = 10.sp, maxLines = 1)
            Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun MacroLegend(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(10.dp).background(color, CircleShape))
        Text("$label: ", color = TextSecondary, fontSize = 12.sp)
        Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BarsChartCanvas(
    values: List<Float>,
    target: Float,
    barColor: Color,
    overTargetColor: Color,
    heightDp: Int
) {
    val maxVal = maxOf(target * 1.15f, values.maxOrNull() ?: 0f, 100f)
    Canvas(modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
        if (values.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val slot = w / values.size
        val barW = (slot * 0.66f).coerceIn(2f, 26.dp.toPx())
        values.forEachIndexed { i, v ->
            val ratio = (v / maxVal).coerceIn(0f, 1f)
            val bh = h * ratio
            val x = i * slot + (slot - barW) / 2f
            drawRect(
                color = if (v > target * 1.12f) overTargetColor else barColor,
                topLeft = Offset(x, h - bh),
                size = Size(barW, bh.coerceAtLeast(if (v > 0f) 3f else 0f))
            )
        }
        val targetY = h - (h * (target / maxVal).coerceIn(0f, 1f))
        drawLine(
            color = CianTech.copy(alpha = 0.85f),
            start = Offset(0f, targetY),
            end = Offset(w, targetY),
            strokeWidth = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
        )
    }
}

@Composable
private fun MacroDonutCanvas(proteinPct: Int, carbsPct: Int, fatPct: Int, sizeDp: Int) {
    val pSweep = proteinPct.coerceAtLeast(0) * 3.6f
    val cSweep = carbsPct.coerceAtLeast(0) * 3.6f
    val fSweep = (360f - pSweep - cSweep).coerceAtLeast(0f)
    Canvas(modifier = Modifier.size(sizeDp.dp).padding(6.dp)) {
        val stroke = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Butt)
        var start = -90f
        if (pSweep > 0f) {
            drawArc(ProteinColor, start, pSweep, false, style = stroke)
            start += pSweep
        }
        if (cSweep > 0f) {
            drawArc(CarbsColor, start, cSweep, false, style = stroke)
            start += cSweep
        }
        if (fSweep > 0f) {
            drawArc(FatColor, start, fSweep, false, style = stroke)
        }
    }
}

@Composable
private fun NutritionGoalsAndFoodsTab(
    userId: Int,
    currentGoal: NutritionGoalDto,
    customFoodsCount: Int,
    totalFoodsCount: Int,
    api: com.kynectia.app.data.api.KynectiaApiService,
    onUpdated: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var kcal by remember(currentGoal) { mutableStateOf(currentGoal.daily_calories.toString()) }
    var protein by remember(currentGoal) { mutableStateOf(fmtNum(currentGoal.protein_g)) }
    var carbs by remember(currentGoal) { mutableStateOf(fmtNum(currentGoal.carbs_g)) }
    var fat by remember(currentGoal) { mutableStateOf(fmtNum(currentGoal.fat_g)) }
    var fiber by remember(currentGoal) { mutableStateOf(fmtNum(currentGoal.fiber_g)) }
    var water by remember(currentGoal) { mutableStateOf(currentGoal.water_ml.toString()) }
    var mealSlots by remember(currentGoal) {
        val raw = currentGoal.meal_slots.map { normalizeMealLabel(it) }.distinctBy { it.lowercase(Locale.ROOT) }
        mutableStateOf(if (raw.isNotEmpty()) raw else DEFAULT_MEAL_SLOTS)
    }
    var newSlotInput by remember { mutableStateOf("") }
    var selectedFormula by remember(currentGoal) { mutableStateOf(currentGoal.calc_formula.ifBlank { "mifflin_st_jeor" }) }
    var busy by remember { mutableStateOf(false) }

    val formulaOptions = remember {
        listOf(
            Triple("mifflin_st_jeor", "Mifflin-St Jeor", "Estándar clínico actual (1990)"),
            Triple("harris_benedict", "Harris-Benedict (1984)", "Versión revisada Roza y Shizgal"),
            Triple("harris_benedict_1919", "Harris-Benedict (1919)", "Ecuación clásica original"),
            Triple("katch_mcardle", "Katch-McArdle", "Basada en masa magra (% grasa)")
        )
    }
    val activeFormulaLabel = formulaOptions.firstOrNull { it.first == selectedFormula }?.second ?: "Mifflin-St Jeor"

    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0x3300E5FF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.TrackChanges, contentDescription = null, tint = CianTech, modifier = Modifier.size(18.dp))
                    Text("Metas diarias personalizadas", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    text = if (currentGoal.is_auto_calculated) "Actualmente calculadas automáticamente con tu perfil físico ($activeFormulaLabel)." else "Actualmente configuradas manualmente.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Text("Autor / fórmula metabólica", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    formulaOptions.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { (code, title, desc) ->
                                val isSelected = selectedFormula == code
                                Surface(
                                    onClick = { selectedFormula = code },
                                    color = if (isSelected) CianTech.copy(alpha = 0.2f) else Color(0x14FFFFFF),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isSelected) CianTech else Color(0x22FFFFFF)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = title,
                                            color = if (isSelected) CianTech else TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = desc,
                                            color = TextSecondary,
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Calorías (kcal)", kcal, { kcal = it }, Modifier.weight(1f))
                    NumField("Agua (ml)", water, { water = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Proteína (g)", protein, { protein = it }, Modifier.weight(1f))
                    NumField("Carbs (g)", carbs, { carbs = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Grasas (g)", fat, { fat = it }, Modifier.weight(1f))
                    NumField("Fibra (g)", fiber, { fiber = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val res = withContext(Dispatchers.IO) {
                                        api.updateNutritionGoals(
                                            UpdateNutritionGoalsRequest(
                                                user_id = userId,
                                                recalculate = true,
                                                calc_formula = selectedFormula
                                            )
                                        )
                                    }
                                    if (res.success) onUpdated("Metas recalculadas con $activeFormulaLabel", false)
                                    else onUpdated(res.message.orEmpty().ifBlank { "Error recalculando metas." }, true)
                                } catch (_: Exception) {
                                    onUpdated("Error de red recalculando metas.", true)
                                } finally { busy = false }
                            }
                        },
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.7f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Recalcular Auto", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val res = withContext(Dispatchers.IO) {
                                        api.updateNutritionGoals(
                                            UpdateNutritionGoalsRequest(
                                                user_id = userId,
                                                recalculate = false,
                                                daily_calories = kcal.toIntOrNull(),
                                                protein_g = protein.replace(',', '.').toDoubleOrNull(),
                                                carbs_g = carbs.replace(',', '.').toDoubleOrNull(),
                                                fat_g = fat.replace(',', '.').toDoubleOrNull(),
                                                fiber_g = fiber.replace(',', '.').toDoubleOrNull(),
                                                water_ml = water.toIntOrNull(),
                                                meal_slots = mealSlots,
                                                calc_formula = selectedFormula
                                            )
                                        )
                                    }
                                    if (res.success) onUpdated("Metas nutricionales guardadas", false)
                                    else onUpdated(res.message.orEmpty().ifBlank { "Error guardando metas." }, true)
                                } catch (_: Exception) {
                                    onUpdated("Error de red guardando metas.", true)
                                } finally { busy = false }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Guardar metas", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        // Configuración dinámica de comidas por día (3, 4, 5, ..., n)
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0x33A3E635)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.RestaurantMenu, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(18.dp))
                    Text("Comidas al día (${mealSlots.size})", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    "Elige un ajuste rápido o agrega todas las comidas que necesites (se sincronizan con la TV).",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 4, 5, 6).forEach { count ->
                        val isMatch = mealSlots.size == count
                        Surface(
                            onClick = { mealSlots = presetMealSlots(count) },
                            color = if (isMatch) KynectiaLime else Color(0x1FFFFFFF),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "$count",
                                color = if (isMatch) Color.Black else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            )
                        }
                    }
                }
                mealSlots.forEachIndexed { idx, slot ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x14FFFFFF), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${idx + 1}. $slot", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (mealSlots.size > 1) {
                            IconButton(
                                onClick = { mealSlots = mealSlots.filterIndexed { i, _ -> i != idx } },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Quitar", tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newSlotInput,
                        onValueChange = { newSlotInput = it },
                        label = { Text("Nueva comida (ej. Pre-entreno)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = mealSlots.size < 20,
                        onClick = {
                            val candidate = newSlotInput.trim().ifBlank { nextSuggestedMealName(mealSlots) }.take(60)
                            if (mealSlots.none { it.equals(candidate, ignoreCase = true) }) {
                                mealSlots = mealSlots + candidate
                            }
                            newSlotInput = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CianTech)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Agregar", tint = Color.Black, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun CreateCustomFoodDialog(
    userId: Int,
    totalFoodsCount: Int,
    customFoodsCount: Int,
    api: com.kynectia.app.data.api.KynectiaApiService,
    onDismiss: () -> Unit,
    onCreated: (String, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var foodName by remember { mutableStateOf("") }
    var foodServing by remember { mutableStateOf("100") }
    var foodUnit by remember { mutableStateOf("g") }
    var foodKcal by remember { mutableStateOf("") }
    var foodP by remember { mutableStateOf("") }
    var foodC by remember { mutableStateOf("") }
    var foodF by remember { mutableStateOf("") }
    var foodPhotoFile by remember { mutableStateOf<File?>(null) }
    var pendingFoodCameraFile by remember { mutableStateOf<File?>(null) }
    var inlineError by remember { mutableStateOf<String?>(null) }

    val foodCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingFoodCameraFile
        if (ok && f != null && f.exists() && f.length() > 0L) foodPhotoFile = f
        pendingFoodCameraFile = null
    }
    val foodCameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val f = createTempMealPhotoFile(ctx)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
            pendingFoodCameraFile = f
            foodCameraLauncher.launch(uri)
        } else {
            inlineError = "Permiso de cámara denegado."
        }
    }
    val foodGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val f = copyUriToTempFile(ctx, uri)
            if (f != null) foodPhotoFile = f
            else inlineError = "No se pudo leer la imagen seleccionada."
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Fastfood, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(20.dp))
                        Column {
                            Text("Agregar alimento propio", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Catálogo: $totalFoodsCount ($customFoodsCount propios)", color = TextSecondary, fontSize = 10.sp)
                        }
                    }
                    IconButton(onClick = { if (!busy) onDismiss() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary)
                    }
                }
                inlineError?.let {
                    Text(it, color = Color(0xFFF87171), fontSize = 11.sp)
                }
                OutlinedTextField(
                    value = foodName,
                    onValueChange = { foodName = it },
                    label = { Text("Nombre (ej. Encebollado casero)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Porción", foodServing, { foodServing = it }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = foodUnit,
                        onValueChange = { foodUnit = it },
                        label = { Text("Unidad") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    NumField("kcal", foodKcal, { foodKcal = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Prot (g)", foodP, { foodP = it }, Modifier.weight(1f))
                    NumField("Carbs (g)", foodC, { foodC = it }, Modifier.weight(1f))
                    NumField("Grasa (g)", foodF, { foodF = it }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                val f = createTempMealPhotoFile(ctx)
                                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                                pendingFoodCameraFile = f
                                foodCameraLauncher.launch(uri)
                            } else {
                                foodCameraPermLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Foto", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { foodGalleryLauncher.launch("image/*") },
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Galería", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                foodPhotoFile?.let { f ->
                    Box(modifier = Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(10.dp))) {
                        AsyncImage(model = f, contentDescription = "Foto del alimento", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Surface(
                            onClick = { foodPhotoFile = null },
                            color = Color(0xAA000000),
                            shape = CircleShape,
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Quitar", tint = Color.White, modifier = Modifier.padding(4.dp).size(16.dp))
                        }
                    }
                }
                Button(
                    enabled = !busy && foodName.trim().length >= 2 && (foodKcal.replace(',', '.').toDoubleOrNull() ?: -1.0) >= 0.0,
                    onClick = {
                        scope.launch {
                            busy = true
                            inlineError = null
                            try {
                                val uploadedUrl = foodPhotoFile?.let { file ->
                                    val part = MultipartBody.Part.createFormData("photo", file.name, file.asRequestBody("image/jpeg".toMediaType()))
                                    val up = withContext(Dispatchers.IO) { api.uploadFoodImage(part) }
                                    if (up.success) up.data?.file_path else null
                                }
                                val res = withContext(Dispatchers.IO) {
                                    api.createNutritionFood(
                                        CreateFoodRequest(
                                            user_id = userId,
                                            name = foodName.trim(),
                                            serving_size = foodServing.replace(',', '.').toDoubleOrNull() ?: 100.0,
                                            serving_unit = foodUnit.trim().ifBlank { "g" },
                                            calories = foodKcal.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                            protein_g = foodP.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                            carbs_g = foodC.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                            fat_g = foodF.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                            image_url = uploadedUrl
                                        )
                                    )
                                }
                                if (res.success) {
                                    onCreated("Alimento agregado a tu catálogo", false)
                                } else {
                                    inlineError = res.message.orEmpty().ifBlank { "No se pudo guardar." }
                                }
                            } catch (_: Exception) {
                                inlineError = "Error de red guardando alimento."
                            } finally { busy = false }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (busy) "Guardando..." else "Guardar alimento en mi catálogo",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun AddMealDialog(
    userId: Int,
    dateIso: String,
    initialMode: Int,
    initialMealType: String,
    mealSlots: List<String>,
    foods: List<FoodCatalogItem>,
    api: com.kynectia.app.data.api.KynectiaApiService,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(initialMode) } // 0=IA Gemini, 1=Catálogo, 2=Manual
    var mealType by remember { mutableStateOf(normalizeMealLabel(initialMealType)) }
    var useCustomMeal by remember { mutableStateOf(false) }
    var customMealInput by remember { mutableStateOf("") }
    var dialogErr by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var saveAlsoToCatalog by remember { mutableStateOf(true) }

    // Campos compartidos de comida a guardar
    var foodName by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("porción") }
    var quantity by remember { mutableStateOf("1") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var fiber by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("manual") }
    var selectedFoodId by remember { mutableStateOf<Int?>(null) }
    var aiPhotoUrl by remember { mutableStateOf<String?>(null) }
    var aiConfidence by remember { mutableStateOf<String?>(null) }

    // Estado IA Gemini
    var aiDescription by remember { mutableStateOf("") }
    var capturedPhotoFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var aiEstimated by remember { mutableStateOf(false) }

    // Estado catálogo
    var search by remember { mutableStateOf("") }
    var selectedCatalogFood by remember { mutableStateOf<FoodCatalogItem?>(null) }
    var multiplier by remember { mutableDoubleStateOf(1.0) }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingCameraFile
        if (ok && f != null && f.exists() && f.length() > 0L) {
            capturedPhotoFile = f
            aiEstimated = false
        }
        pendingCameraFile = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val f = createTempMealPhotoFile(context)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            pendingCameraFile = f
            takePictureLauncher.launch(uri)
        } else {
            dialogErr = "Permiso de cámara denegado."
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val f = copyUriToTempFile(context, uri)
            if (f != null) {
                capturedPhotoFile = f
                aiEstimated = false
            } else {
                dialogErr = "No se pudo leer la imagen seleccionada."
            }
        }
    }

    fun openCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val f = createTempMealPhotoFile(context)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            pendingCameraFile = f
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun analyzeWithGemini() {
        if (capturedPhotoFile == null && aiDescription.isBlank()) {
            dialogErr = "Toma una foto del plato o escribe una descripción."
            return
        }
        dialogErr = null
        scope.launch {
            isBusy = true
            try {
                val res = withContext(Dispatchers.IO) {
                    val uidBody = userId.toString().toRequestBody("text/plain".toMediaType())
                    val descBody = aiDescription.trim().takeIf { it.isNotEmpty() }?.toRequestBody("text/plain".toMediaType())
                    val photoPart = capturedPhotoFile?.let { file ->
                        MultipartBody.Part.createFormData("photo", file.name, file.asRequestBody("image/jpeg".toMediaType()))
                    }
                    api.estimateMealWithAi(uidBody, descBody, photoPart)
                }
                if (res.success && res.data != null) {
                    val d = res.data
                    foodName = d.food_name
                    unit = d.serving_description.ifBlank { "porción" }
                    quantity = "1"
                    kcal = d.calories.toInt().toString()
                    protein = fmtNum(d.protein_g)
                    carbs = fmtNum(d.carbs_g)
                    fat = fmtNum(d.fat_g)
                    fiber = fmtNum(d.fiber_g)
                    notes = d.notes
                    source = d.source
                    aiPhotoUrl = d.photo_url
                    aiConfidence = d.confidence
                    selectedFoodId = null
                    aiEstimated = true
                } else {
                    dialogErr = res.message.orEmpty().ifBlank { "No se pudo analizar la comida." }
                }
            } catch (e: Exception) {
                dialogErr = "Error comunicando con Gemini IA: ${e.message ?: "red"}"
            } finally {
                isBusy = false
            }
        }
    }

    fun saveLog() {
        val cleanName = foodName.trim()
        val calVal = kcal.replace(',', '.').toDoubleOrNull()
        if (cleanName.isBlank() || calVal == null || calVal < 0) {
            dialogErr = "Ingresa el nombre y las calorías válidas."
            return
        }
        val resolvedMealType = if (useCustomMeal && customMealInput.trim().isNotEmpty()) {
            customMealInput.trim().take(60)
        } else {
            normalizeMealLabel(mealType)
        }
        dialogErr = null
        scope.launch {
            isBusy = true
            try {
                // Si viene de modo manual con foto tomada/elegida pero aún no subida, subirla ahora
                var finalPhotoUrl = aiPhotoUrl
                if (finalPhotoUrl.isNullOrBlank() && capturedPhotoFile != null) {
                    val file = capturedPhotoFile!!
                    val part = MultipartBody.Part.createFormData("photo", file.name, file.asRequestBody("image/jpeg".toMediaType()))
                    val up = withContext(Dispatchers.IO) { api.uploadFoodImage(part) }
                    if (up.success) finalPhotoUrl = up.data?.file_path
                }

                // Si el usuario marcó guardar también en su catálogo propio (ej. comida creada con IA o manual)
                var finalFoodId = selectedFoodId
                if (saveAlsoToCatalog && (mode == 0 || mode == 2) && selectedFoodId == null) {
                    try {
                        val foodRes = withContext(Dispatchers.IO) {
                            api.createNutritionFood(
                                CreateFoodRequest(
                                    user_id = userId,
                                    name = cleanName,
                                    serving_size = quantity.replace(',', '.').toDoubleOrNull() ?: 1.0,
                                    serving_unit = unit.ifBlank { "porción" },
                                    calories = calVal,
                                    protein_g = protein.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                    carbs_g = carbs.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                    fat_g = fat.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                    fiber_g = fiber.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                    image_url = finalPhotoUrl
                                )
                            )
                        }
                        if (foodRes.success && foodRes.data != null) {
                            finalFoodId = foodRes.data.id
                        }
                    } catch (_: Exception) {}
                }

                val res = withContext(Dispatchers.IO) {
                    api.createNutritionLog(
                        CreateNutritionLogRequest(
                            user_id = userId,
                            log_date = dateIso,
                            meal_type = resolvedMealType,
                            food_id = finalFoodId,
                            food_name = cleanName,
                            quantity = quantity.replace(',', '.').toDoubleOrNull() ?: 1.0,
                            unit = unit.ifBlank { "porción" },
                            calories = calVal,
                            protein_g = protein.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            carbs_g = carbs.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            fat_g = fat.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            fiber_g = fiber.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            source = source,
                            photo_url = finalPhotoUrl,
                            notes = notes.trim().ifBlank { null }
                        )
                    )
                }
                if (res.success) onSaved(resolvedMealType)
                else dialogErr = res.message.orEmpty().ifBlank { "No se pudo guardar la comida." }
            } catch (_: Exception) {
                dialogErr = "Error de red guardando la comida."
            } finally {
                isBusy = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = DarkBackground,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Registrar comida", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextSecondary) }
                }

                // Selector dinámico de comida (n comidas + opción "+ Otra")
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    mealSlots.forEach { slot ->
                        val sel = !useCustomMeal && mealType.equals(slot, ignoreCase = true)
                        FilterChip(
                            selected = sel,
                            onClick = {
                                useCustomMeal = false
                                mealType = slot
                            },
                            label = { Text(slot, fontSize = 11.sp) }
                        )
                    }
                    FilterChip(
                        selected = useCustomMeal,
                        onClick = {
                            useCustomMeal = true
                            if (customMealInput.isBlank()) customMealInput = nextSuggestedMealName(mealSlots)
                        },
                        label = { Text("+ Otra", fontSize = 11.sp) }
                    )
                }
                if (useCustomMeal) {
                    OutlinedTextField(
                        value = customMealInput,
                        onValueChange = { customMealInput = it },
                        label = { Text("Nombre de esta comida (ej. Pre-entreno, Comida 5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Selector modo
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "IA Foto/Texto", 1 to "Catálogo", 2 to "Manual").forEach { (idx, lbl) ->
                        val sel = mode == idx
                        Surface(
                            onClick = {
                                mode = idx
                                dialogErr = null
                                if (idx == 2) {
                                    source = "manual"
                                    selectedFoodId = null
                                }
                            },
                            color = if (sel) CianTech else DarkSurface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) Color.Black else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                dialogErr?.let {
                    Text(it, color = Color(0xFFF87171), fontSize = 11.sp)
                }

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (mode) {
                        0 -> {
                            // IA Gemini con Cámara o Galería + Texto
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { openCamera() },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tomar foto", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                OutlinedButton(
                                    onClick = { galleryLauncher.launch("image/*") },
                                    enabled = !isBusy,
                                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.7f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Galería", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            capturedPhotoFile?.let { f ->
                                Box(modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp))) {
                                    AsyncImage(
                                        model = f,
                                        contentDescription = "Foto del plato",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        onClick = { capturedPhotoFile = null; aiEstimated = false },
                                        color = Color(0xAA000000),
                                        shape = CircleShape,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Quitar foto", tint = Color.White, modifier = Modifier.padding(4.dp).size(18.dp))
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = aiDescription,
                                onValueChange = { aiDescription = it },
                                label = { Text("Nota o descripción (opcional si hay foto)") },
                                placeholder = { Text("Ej: arroz con pollo, ensalada y 1 plátano") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { analyzeWithGemini() },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = CianTech),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Analizando con Gemini...", color = Color.Black, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Analizar calorías con Gemini IA", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                                }
                            }

                            if (aiEstimated) {
                                Surface(
                                    color = Color(0x1C00E5FF),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Estimación editable", color = CianTech, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                            aiConfidence?.let {
                                                Text("Confianza: $it", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        if (notes.isNotBlank()) Text(notes, color = TextSecondary, fontSize = 11.sp)
                                        OutlinedTextField(value = foodName, onValueChange = { foodName = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            NumField("kcal", kcal, { kcal = it }, Modifier.weight(1f))
                                            NumField("Prot (g)", protein, { protein = it }, Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            NumField("Carbs (g)", carbs, { carbs = it }, Modifier.weight(1f))
                                            NumField("Grasa (g)", fat, { fat = it }, Modifier.weight(1f))
                                            NumField("Fibra (g)", fiber, { fiber = it }, Modifier.weight(1f))
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth().clickable { saveAlsoToCatalog = !saveAlsoToCatalog }
                                        ) {
                                            Checkbox(checked = saveAlsoToCatalog, onCheckedChange = { saveAlsoToCatalog = it })
                                            Text("Guardar también en mi catálogo (con su foto)", color = TextPrimary, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            // Catálogo
                            OutlinedTextField(
                                value = search,
                                onValueChange = { search = it },
                                label = { Text("Buscar alimento (ej. pollo, avena, huevo)") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val filtered = remember(foods, search) {
                                val q = search.trim().lowercase()
                                if (q.isBlank()) foods.take(30) else foods.filter { it.name.lowercase().contains(q) }.take(40)
                            }
                            selectedCatalogFood?.let { sel ->
                                Surface(
                                    color = KynectiaLime.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("${sel.name} (${fmtNum(sel.serving_size)} ${sel.serving_unit})", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { m ->
                                                FilterChip(
                                                    selected = multiplier == m,
                                                    onClick = {
                                                        multiplier = m
                                                        foodName = sel.name
                                                        selectedFoodId = sel.id
                                                        quantity = fmtNum(sel.serving_size * m)
                                                        unit = sel.serving_unit
                                                        kcal = fmtNum(sel.calories * m)
                                                        protein = fmtNum(sel.protein_g * m)
                                                        carbs = fmtNum(sel.carbs_g * m)
                                                        fat = fmtNum(sel.fat_g * m)
                                                        fiber = fmtNum(sel.fiber_g * m)
                                                        source = "catalog"
                                                    },
                                                    label = { Text("${fmtNum(m)}×", fontSize = 10.sp) }
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Total: $kcal kcal · P ${protein}g · C ${carbs}g · G ${fat}g",
                                            color = KynectiaLime,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            filtered.forEach { item ->
                                Surface(
                                    onClick = {
                                        selectedCatalogFood = item
                                        multiplier = 1.0
                                        foodName = item.name
                                        selectedFoodId = item.id
                                        quantity = fmtNum(item.serving_size)
                                        unit = item.serving_unit
                                        kcal = fmtNum(item.calories)
                                        protein = fmtNum(item.protein_g)
                                        carbs = fmtNum(item.carbs_g)
                                        fat = fmtNum(item.fat_g)
                                        fiber = fmtNum(item.fiber_g)
                                        source = "catalog"
                                        aiPhotoUrl = item.image_url
                                    },
                                    color = if (selectedCatalogFood?.id == item.id) Color(0x2800E5FF) else DarkSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val thumbUrl = item.image_url?.let { ApiClient.resolveMediaUrl(context, it) }
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (!thumbUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = thumbUrl,
                                                contentDescription = item.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text("${fmtNum(item.serving_size)} ${item.serving_unit} · P ${fmtNum(item.protein_g)}g · C ${fmtNum(item.carbs_g)}g · G ${fmtNum(item.fat_g)}g", color = TextSecondary, fontSize = 10.sp)
                                        }
                                        Text("${item.calories.toInt()} kcal", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }

                        2 -> {
                            // Manual
                            OutlinedTextField(value = foodName, onValueChange = { foodName = it }, label = { Text("Nombre de la comida") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumField("Cantidad", quantity, { quantity = it }, Modifier.weight(1f))
                                OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unidad") }, singleLine = true, modifier = Modifier.weight(1f))
                                NumField("kcal", kcal, { kcal = it }, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumField("Prot (g)", protein, { protein = it }, Modifier.weight(1f))
                                NumField("Carbs (g)", carbs, { carbs = it }, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumField("Grasa (g)", fat, { fat = it }, Modifier.weight(1f))
                                NumField("Fibra (g)", fiber, { fiber = it }, Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { openCamera() },
                                    enabled = !isBusy,
                                    border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = KynectiaLime, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Foto", color = KynectiaLime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { galleryLauncher.launch("image/*") },
                                    enabled = !isBusy,
                                    border = BorderStroke(1.dp, CianTech.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Galería", color = CianTech, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            capturedPhotoFile?.let { f ->
                                Box(modifier = Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(10.dp))) {
                                    AsyncImage(model = f, contentDescription = "Foto de referencia", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Surface(
                                        onClick = { capturedPhotoFile = null; aiPhotoUrl = null },
                                        color = Color(0xAA000000),
                                        shape = CircleShape,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Quitar", tint = Color.White, modifier = Modifier.padding(4.dp).size(16.dp))
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { saveAlsoToCatalog = !saveAlsoToCatalog }
                            ) {
                                Checkbox(checked = saveAlsoToCatalog, onCheckedChange = { saveAlsoToCatalog = it })
                                Text("Guardar también en mi catálogo de alimentos", color = TextPrimary, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Button(
                    onClick = { saveLog() },
                    enabled = !isBusy && foodName.isNotBlank() && kcal.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Guardar comida", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
