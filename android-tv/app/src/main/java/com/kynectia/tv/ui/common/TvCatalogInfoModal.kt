package com.kynectia.tv.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.Log
import coil.compose.AsyncImage
import com.kynectia.tv.data.EquipmentItem
import com.kynectia.tv.data.MuscleGroup
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvLocalMediaCache
import com.kynectia.tv.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

sealed class TvCatalogInfoTarget {
    data class Muscle(val name: String, val id: Int? = null) : TvCatalogInfoTarget()
    data class Equipment(val name: String, val id: Int? = null) : TvCatalogInfoTarget()
}

object TvCatalogInfoController {
    private const val TAG = "TvCatalogInfo"
    private const val CACHE_TTL_MS = 60_000L

    private val _target = MutableStateFlow<TvCatalogInfoTarget?>(null)
    val target: StateFlow<TvCatalogInfoTarget?> = _target.asStateFlow()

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
        _target.value = TvCatalogInfoTarget.Muscle(clean, id)
    }

    fun openEquipment(name: String?, id: Int? = null) {
        val clean = name?.trim()?.takeIf { it.isNotBlank() } ?: return
        _target.value = TvCatalogInfoTarget.Equipment(clean, id)
    }

    fun dismiss() {
        _target.value = null
    }

    suspend fun getMuscles(forceRefresh: Boolean = false): List<MuscleGroup> {
        val isFresh = cachedMuscles.isNotEmpty() && (System.currentTimeMillis() - cachedMusclesAtMs) < CACHE_TTL_MS
        if (!forceRefresh && isFresh) return cachedMuscles
        return try {
            val res = withContext(Dispatchers.IO) { TvApiClient.getService().getMuscles() }
            val list = res.data.orEmpty()
            if (list.isNotEmpty()) {
                cachedMuscles = list
                cachedMusclesAtMs = System.currentTimeMillis()
            }
            list.ifEmpty { cachedMuscles }
        } catch (e: Exception) {
            Log.e(TAG, "Error obteniendo grupos musculares: ${e.message}", e)
            cachedMuscles
        }
    }

    suspend fun getEquipment(forceRefresh: Boolean = false): List<EquipmentItem> {
        val isFresh = cachedEquipment.isNotEmpty() && (System.currentTimeMillis() - cachedEquipmentAtMs) < CACHE_TTL_MS
        if (!forceRefresh && isFresh) return cachedEquipment
        return try {
            val res = withContext(Dispatchers.IO) { TvApiClient.getService().getEquipment() }
            val list = res.data.orEmpty()
            if (list.isNotEmpty()) {
                cachedEquipment = list
                cachedEquipmentAtMs = System.currentTimeMillis()
            }
            list.ifEmpty { cachedEquipment }
        } catch (e: Exception) {
            Log.e(TAG, "Error obteniendo implementos: ${e.message}", e)
            cachedEquipment
        }
    }
}

private fun formatTvEquipmentCategoryEs(category: String?): String = when (category?.lowercase()) {
    "free_weights" -> "Pesas Libres"
    "machines" -> "Máquinas"
    "bodyweight" -> "Peso Corporal"
    "accessories" -> "Accesorios"
    "resistance" -> "Resistencia"
    else -> "Implemento"
}

@Composable
fun TvCatalogInfoHost() {
    val activeTarget by TvCatalogInfoController.target.collectAsState()
    val target = activeTarget ?: return

    val closeFocus = remember { FocusRequester() }
    var loading by remember(target) { mutableStateOf(true) }
    var muscle by remember(target) { mutableStateOf<MuscleGroup?>(null) }
    var equipment by remember(target) { mutableStateOf<EquipmentItem?>(null) }

    LaunchedEffect(target) {
        loading = true
        when (target) {
            is TvCatalogInfoTarget.Muscle -> {
                var list = TvCatalogInfoController.getMuscles()
                var match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                    ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                if (match == null || match.image_url.isNullOrBlank() || match.description.isNullOrBlank()) {
                    list = TvCatalogInfoController.getMuscles(forceRefresh = true)
                    match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                        ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                        ?: match
                }
                muscle = match
            }
            is TvCatalogInfoTarget.Equipment -> {
                var list = TvCatalogInfoController.getEquipment()
                var match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                    ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                if (match == null || match.image_url.isNullOrBlank() || match.description.isNullOrBlank()) {
                    list = TvCatalogInfoController.getEquipment(forceRefresh = true)
                    match = list.find { (target.id != null && it.id == target.id) || it.name.equals(target.name, ignoreCase = true) }
                        ?: list.find { it.name.contains(target.name, ignoreCase = true) || target.name.contains(it.name, ignoreCase = true) }
                        ?: match
                }
                equipment = match
            }
        }
        loading = false
    }

    val isMuscle = target is TvCatalogInfoTarget.Muscle
    val title = when (target) {
        is TvCatalogInfoTarget.Muscle -> muscle?.name ?: target.name
        is TvCatalogInfoTarget.Equipment -> equipment?.name ?: target.name
    }
    val description = when (target) {
        is TvCatalogInfoTarget.Muscle -> muscle?.description
        is TvCatalogInfoTarget.Equipment -> equipment?.description
    }
    val rawImageUrl = when (target) {
        is TvCatalogInfoTarget.Muscle -> muscle?.image_url
        is TvCatalogInfoTarget.Equipment -> equipment?.image_url
    }
    val imageUrl = rawImageUrl?.takeIf { it.isNotBlank() }?.let { raw ->
        TvLocalMediaCache.getLocalUri(raw) ?: TvApiClient.resolveRemoteMediaUrl(raw)
    }
    val exercisesCount = when (target) {
        is TvCatalogInfoTarget.Muscle -> muscle?.exercises_count
        is TvCatalogInfoTarget.Equipment -> equipment?.exercises_count
    }
    val accent = if (isMuscle) SuccessGreen else CianTech

    TvOrientedDialog(
        onDismissRequest = { TvCatalogInfoController.dismiss() },
        dismissOnClickOutside = true
    ) {
        LaunchedEffect(target) {
            for (attempt in 1..6) {
                delay(if (attempt == 1) 80L else 100L)
                if (closeFocus.safeRequestFocus()) break
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(2.dp, accent.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 560.dp)
                .heightIn(max = 620.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(DarkBackground)
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            onError = { err ->
                                Log.e("TvCatalogInfo", "Error cargando portada ($imageUrl): ${err.result.throwable.message}")
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMuscle) Icons.Default.AccessibilityNew else Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = accent.copy(alpha = 0.55f),
                                modifier = Modifier.size(56.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x28000000), Color(0xD8060C16))
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accent.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.8f))
                            ) {
                                Text(
                                    text = if (isMuscle) "GRUPO MUSCULAR" else "IMPLEMENTO DEPORTIVO",
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.5.dp)
                                )
                            }
                            if (!isMuscle && !equipment?.category.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0x66000000),
                                    border = BorderStroke(1.dp, Color(0x55FFFFFF))
                                ) {
                                    Text(
                                        text = formatTvEquipmentCategoryEs(equipment?.category),
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = 23.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (loading) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = accent, modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                        }
                    } else {
                        if (exercisesCount != null && exercisesCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = if (exercisesCount == 1) "1 ejercicio vinculado" else "$exercisesCount ejercicios vinculados",
                                    color = TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Text(
                            text = "DESCRIPCIÓN",
                            color = accent,
                            fontSize = 10.sp,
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
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }

                    var closeFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { TvCatalogInfoController.dismiss() },
                        color = if (closeFocused) Color(0xFF0F172A) else accent,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(if (closeFocused) 2.5.dp else 1.dp, if (closeFocused) Color.White else accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(closeFocus)
                            .onFocusChanged { closeFocused = it.isFocused }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cerrar",
                                color = if (closeFocused) Color.White else Color(0xFF061018),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
