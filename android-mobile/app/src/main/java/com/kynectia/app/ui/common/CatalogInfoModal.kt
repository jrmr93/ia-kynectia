package com.kynectia.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.EquipmentItem
import com.kynectia.app.data.model.MuscleGroup
import com.kynectia.app.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

sealed class CatalogInfoTarget {
    data class Muscle(val name: String, val id: Int? = null) : CatalogInfoTarget()
    data class Equipment(val name: String, val id: Int? = null) : CatalogInfoTarget()
}

object CatalogInfoController {
    private const val CACHE_TTL_MS = 60_000L

    private val _target = MutableStateFlow<CatalogInfoTarget?>(null)
    val target: StateFlow<CatalogInfoTarget?> = _target.asStateFlow()

    @Volatile
    private var cachedMuscles: List<MuscleGroup> = emptyList()

    @Volatile
    private var cachedMusclesAtMs: Long = 0L

    @Volatile
    private var cachedEquipment: List<EquipmentItem> = emptyList()

    @Volatile
    private var cachedEquipmentAtMs: Long = 0L

    fun openMuscle(name: String?, id: Int? = null) {
        val clean = name?.trim()?.takeIf { it.isNotBlank() } ?: return
        _target.value = CatalogInfoTarget.Muscle(clean, id)
    }

    fun openEquipment(name: String?, id: Int? = null) {
        val clean = name?.trim()?.takeIf { it.isNotBlank() } ?: return
        _target.value = CatalogInfoTarget.Equipment(clean, id)
    }

    fun dismiss() {
        _target.value = null
    }

    suspend fun getMuscles(context: android.content.Context, forceRefresh: Boolean = false): List<MuscleGroup> {
        val isFresh = cachedMuscles.isNotEmpty() && (System.currentTimeMillis() - cachedMusclesAtMs) < CACHE_TTL_MS
        if (!forceRefresh && isFresh) return cachedMuscles
        return try {
            val res = withContext(Dispatchers.IO) { ApiClient.getService(context).getMuscles() }
            val list = res.data.orEmpty()
            if (list.isNotEmpty()) {
                cachedMuscles = list
                cachedMusclesAtMs = System.currentTimeMillis()
            }
            list.ifEmpty { cachedMuscles }
        } catch (_: Exception) {
            cachedMuscles
        }
    }

    suspend fun getEquipment(context: android.content.Context, forceRefresh: Boolean = false): List<EquipmentItem> {
        val isFresh = cachedEquipment.isNotEmpty() && (System.currentTimeMillis() - cachedEquipmentAtMs) < CACHE_TTL_MS
        if (!forceRefresh && isFresh) return cachedEquipment
        return try {
            val res = withContext(Dispatchers.IO) { ApiClient.getService(context).getEquipment() }
            val list = res.data.orEmpty()
            if (list.isNotEmpty()) {
                cachedEquipment = list
                cachedEquipmentAtMs = System.currentTimeMillis()
            }
            list.ifEmpty { cachedEquipment }
        } catch (_: Exception) {
            cachedEquipment
        }
    }
}

private fun formatEquipmentCategoryEs(category: String?): String = when (category?.lowercase()) {
    "free_weights" -> "Pesas Libres"
    "machines" -> "Máquinas"
    "bodyweight" -> "Peso Corporal"
    "accessories" -> "Accesorios"
    "resistance" -> "Resistencia"
    else -> "Implemento"
}

@Composable
fun GlobalCatalogInfoHost() {
    val activeTarget by CatalogInfoController.target.collectAsState()
    val context = LocalContext.current

    val target = activeTarget ?: return

    var loading by remember(target) { mutableStateOf(true) }
    var muscle by remember(target) { mutableStateOf<MuscleGroup?>(null) }
    var equipment by remember(target) { mutableStateOf<EquipmentItem?>(null) }

    LaunchedEffect(target) {
        loading = true
        when (target) {
            is CatalogInfoTarget.Muscle -> {
                var list = CatalogInfoController.getMuscles(context)
                var match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                    ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                if (match == null || match.image_url.isNullOrBlank() || match.description.isNullOrBlank()) {
                    list = CatalogInfoController.getMuscles(context, forceRefresh = true)
                    match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                        ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                        ?: match
                }
                muscle = match
            }
            is CatalogInfoTarget.Equipment -> {
                var list = CatalogInfoController.getEquipment(context)
                var match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                    ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                if (match == null || match.image_url.isNullOrBlank() || match.description.isNullOrBlank()) {
                    list = CatalogInfoController.getEquipment(context, forceRefresh = true)
                    match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                        ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                        ?: match
                }
                equipment = match
            }
        }
        loading = false
    }

    val isMuscle = target is CatalogInfoTarget.Muscle
    val title = when (target) {
        is CatalogInfoTarget.Muscle -> muscle?.name ?: target.name
        is CatalogInfoTarget.Equipment -> equipment?.name ?: target.name
    }
    val description = when (target) {
        is CatalogInfoTarget.Muscle -> muscle?.description
        is CatalogInfoTarget.Equipment -> equipment?.description
    }
    val rawImageUrl = when (target) {
        is CatalogInfoTarget.Muscle -> muscle?.image_url
        is CatalogInfoTarget.Equipment -> equipment?.image_url
    }
    val imageUrl = ApiClient.resolveMediaUrl(context, rawImageUrl)
    val exercisesCount = when (target) {
        is CatalogInfoTarget.Muscle -> muscle?.exercises_count
        is CatalogInfoTarget.Equipment -> equipment?.exercises_count
    }
    val accent = if (isMuscle) SuccessGreen else CianTech

    Dialog(
        onDismissRequest = { CatalogInfoController.dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Portada con overlay
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(DarkBackground)
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isMuscle) Icons.Default.AccessibilityNew else Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = accent.copy(alpha = 0.55f),
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x33000000), Color(0xCC060C16))
                                )
                            )
                    )

                    IconButton(
                        onClick = { CatalogInfoController.dismiss() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xAA000000))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cerrar",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accent.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = if (isMuscle) "GRUPO MUSCULAR" else "IMPLEMENTO DEPORTIVO",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                            if (!isMuscle && !equipment?.category.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0x66000000),
                                    border = BorderStroke(1.dp, Color(0x55FFFFFF))
                                ) {
                                    Text(
                                        text = formatEquipmentCategoryEs(equipment?.category),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = 25.sp
                        )
                    }
                }

                // Contenido informativo
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (loading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    } else {
                        if (exercisesCount != null && exercisesCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = accent.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMuscle) Icons.Default.AccessibilityNew else Icons.Default.FitnessCenter,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (exercisesCount == 1) "1 ejercicio vinculado" else "$exercisesCount ejercicios vinculados",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Text(
                            text = "DESCRIPCIÓN",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = description?.takeIf { it.isNotBlank() }
                                ?: if (isMuscle) {
                                    "No hay descripción detallada registrada para este grupo muscular en el panel web."
                                } else {
                                    "No hay descripción detallada registrada para este implemento en el panel web."
                                },
                            color = TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { CatalogInfoController.dismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text("Cerrar", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
