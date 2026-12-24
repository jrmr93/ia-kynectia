package com.kynectia.app.ui.exercises

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.Exercise
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.CatalogInfoController
import com.kynectia.app.ui.common.KynectiaBrandLogo
import com.kynectia.app.ui.common.SubscriptionPlanBadge
import com.kynectia.app.ui.player.ExerciseVideoPlayer
import com.kynectia.app.utils.VideoThumbnailManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisesScreen(
    viewModel: ExercisesViewModel
) {
    val state by viewModel.uiState.collectAsState()
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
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
                            text = "EJERCICIOS",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            color = CianTech,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground),
                actions = {
                    SubscriptionPlanBadge(modifier = Modifier.padding(end = 4.dp))
                    if (isTvConnected) {
                        IconButton(onClick = { TvCastManager.rotateTvScreen(context) }) {
                            Icon(
                                Icons.Default.ScreenRotation,
                                contentDescription = "Girar Pantalla TV",
                                tint = CianTech
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.loadData() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Recargar", tint = TextPrimary)
                    }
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
            // Buscador
            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                    placeholder = { Text("Buscar por nombre o músculo...", color = TextMuted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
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

            // Filtro por Músculo
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = state.selectedMuscle == null,
                            onClick = { viewModel.onMuscleSelected(null) },
                            label = { Text("Todos") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Color(0xFF0D1117),
                                containerColor = DarkSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.selectedMuscle == null,
                                borderColor = DarkBorder,
                                selectedBorderColor = KynectiaLime
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    items(state.muscles) { muscle ->
                        val isSelected = state.selectedMuscle == muscle.name
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.onMuscleSelected(if (isSelected) null else muscle.name) },
                            label = { Text(muscle.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KynectiaLime,
                                selectedLabelColor = Color(0xFF0D1117),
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

            if (state.isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KynectiaLime)
                    }
                }
            } else if (state.exercises.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        Text("No se encontraron ejercicios.", color = TextSecondary)
                    }
                }
            } else {
                items(state.exercises) { exercise ->
                    ExerciseCard(
                        exercise = exercise,
                        onClick = { viewModel.showExerciseDetail(exercise) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Modal de Detalle de Ejercicio
        state.selectedExerciseDetail?.let { exercise ->
            ExerciseDetailDialog(
                exercise = exercise,
                onDismiss = { viewModel.dismissExerciseDetail() }
            )
        }
    }
}

@Composable
fun ExerciseCard(
    exercise: Exercise,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val context = LocalContext.current
            val resolvedVideoUrl = ApiClient.resolveMediaUrl(context, exercise.demo_video_url)
            val capturedThumb = VideoThumbnailManager.capturedThumbnails[exercise.id]
            val resolvedImageUrl = VideoThumbnailManager.resolveEffectiveImageUrl(
                context = context,
                exerciseId = exercise.id,
                demoImageUrl = exercise.demo_image_url ?: capturedThumb
            )
            val hasVideo = !resolvedVideoUrl.isNullOrBlank()

            LaunchedEffect(exercise.id, exercise.demo_image_url, exercise.demo_video_url) {
                if (exercise.demo_image_url.isNullOrBlank() && !exercise.demo_video_url.isNullOrBlank()) {
                    VideoThumbnailManager.ensureThumbnailFromVideo(
                        context = context,
                        exerciseId = exercise.id,
                        demoImageUrl = exercise.demo_image_url,
                        demoVideoUrl = exercise.demo_video_url
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!resolvedImageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = resolvedImageUrl,
                        contentDescription = exercise.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        Icons.Default.FitnessCenter,
                        contentDescription = null,
                        tint = KynectiaLime.copy(alpha = 0.7f),
                        modifier = Modifier.size(36.dp)
                    )
                }

                if (hasVideo) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.75f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = KynectiaLime,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "VÍDEO",
                                color = KynectiaLime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                exercise.name_en?.trim()?.takeIf { it.isNotBlank() && !it.equals(exercise.name.trim(), ignoreCase = true) }?.let { nameEn ->
                    Text(
                        text = nameEn,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        color = KynectiaBlueLight.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                exercise.primary_muscle_name?.let { muscle ->
                    Surface(
                        onClick = { CatalogInfoController.openMuscle(muscle, exercise.primary_muscle_group_id) },
                        shape = RoundedCornerShape(999.dp),
                        color = KynectiaLime.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, KynectiaLime.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Músculo: $muscle",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = KynectiaLime,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = exercise.description ?: "Toca para ver instrucciones de ejecución.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2
                )
            }

            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailDialog(
    exercise: Exercise,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val subscription by TrainingRepository.userSubscription.collectAsState()
    val features = subscription.features

    val resolvedVideoUrl = ApiClient.resolveMediaUrl(context, exercise.demo_video_url)
    val capturedThumb = VideoThumbnailManager.capturedThumbnails[exercise.id]
    val resolvedImageUrl = VideoThumbnailManager.resolveEffectiveImageUrl(
        context = context,
        exerciseId = exercise.id,
        demoImageUrl = exercise.demo_image_url ?: capturedThumb
    )

    LaunchedEffect(exercise.id, exercise.demo_image_url, exercise.demo_video_url) {
        if (exercise.demo_image_url.isNullOrBlank() && !exercise.demo_video_url.isNullOrBlank()) {
            VideoThumbnailManager.ensureThumbnailFromVideo(
                context = context,
                exerciseId = exercise.id,
                demoImageUrl = exercise.demo_image_url,
                demoVideoUrl = exercise.demo_video_url
            )
        }
    }

    val difficultyLabel = when (exercise.difficulty_level.lowercase()) {
        "beginner" -> "Principiante"
        "advanced" -> "Avanzado"
        else -> "Intermedio"
    }
    val difficultyColor = when (exercise.difficulty_level.lowercase()) {
        "beginner" -> SuccessGreen
        "advanced" -> CalorieOrange
        else -> CianTech
    }
    val typeLabel = when (exercise.exercise_type.lowercase()) {
        "cardio" -> "Cardio"
        "flexibility" -> "Flexibilidad / Core"
        "hiit" -> "HIIT Metabólico"
        "plyometric" -> "Pliometría"
        else -> "Fuerza / Hipertrofia"
    }
    val equipmentNames = exercise.resolvedEquipmentNames()
    val secondaryMuscles = exercise.secondary_muscles.map { it.name }.filter { it.isNotBlank() }

    val parsedSteps = remember(exercise.execution_instructions) {
        (exercise.execution_instructions ?: "")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.replace(Regex("^\\d+[\\.\\)]\\s*"), "") }
    }

    val parsedSafetyTips = remember(exercise.safety_recommendations) {
        (exercise.safety_recommendations ?: "")
            .split("\n")
            .map { it.trim().removePrefix("•").removePrefix("-").trim() }
            .filter { it.isNotBlank() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = DarkBackground
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        expandedHeight = 52.dp,
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Volver",
                                    tint = TextPrimary
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = "FICHA TÉCNICA",
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    color = CianTech,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = exercise.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            SubscriptionPlanBadge(
                                modifier = Modifier.padding(end = 12.dp),
                                subscription = subscription
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
                    )
                },
                bottomBar = {
                    Surface(
                        color = DarkSurface,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = KynectiaLime,
                                contentColor = Blanco
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "CERRAR FICHA",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                },
                containerColor = DarkBackground
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. PANEL MULTIMEDIA HERO (Formato vertical 9:16 para visualizar el ejercicio completo)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = Color.Black,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!resolvedVideoUrl.isNullOrBlank() && features.allowVideoPlayback) {
                                if (!resolvedImageUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = resolvedImageUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        alpha = 0.2f
                                    )
                                }
                                ExerciseVideoPlayer(
                                    videoUrl = resolvedVideoUrl,
                                    cornerRadius = 12.dp,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(9f / 16f)
                                )
                            } else if (!resolvedImageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = resolvedImageUrl,
                                    contentDescription = exercise.name,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(9f / 16f),
                                    contentScale = ContentScale.Fit
                                )
                                if (!resolvedVideoUrl.isNullOrBlank() && !features.allowVideoPlayback) {
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xD908142C),
                                        border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.7f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Lock,
                                                contentDescription = null,
                                                tint = CalorieOrange,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Reproducción de video bloqueada en ${subscription.planName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Blanco,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.FitnessCenter,
                                        contentDescription = null,
                                        tint = CianTech.copy(alpha = 0.6f),
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Sin vista previa multimedia",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
                    }

                    // 2. PANEL DE TÍTULO Y RESUMEN
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = DarkSurface,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = exercise.name,
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                fontSize = 20.sp,
                                color = TextPrimary
                            )
                            exercise.name_en?.trim()?.takeIf { it.isNotBlank() && !it.equals(exercise.name.trim(), ignoreCase = true) }?.let { nameEn ->
                                Text(
                                    text = nameEn,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                    color = KynectiaBlueLight.copy(alpha = 0.88f)
                                )
                            }
                            if (!exercise.description.isNullOrBlank()) {
                                Text(
                                    text = exercise.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }

                    // 3. CUADRÍCULA 2x2 DE PANELES DE METADATOS
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ExerciseGridMetricPanel(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Default.AccessibilityNew,
                                accentColor = CianTech,
                                label = "MÚSCULO PRINCIPAL",
                                value = exercise.primary_muscle_name ?: "General",
                                onClick = exercise.primary_muscle_name?.takeIf { it.isNotBlank() }?.let { mName ->
                                    { CatalogInfoController.openMuscle(mName, exercise.primary_muscle_group_id) }
                                }
                            )
                            ExerciseGridMetricPanel(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Default.Speed,
                                accentColor = difficultyColor,
                                label = "DIFICULTAD",
                                value = difficultyLabel
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ExerciseGridMetricPanel(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Default.Bolt,
                                accentColor = KynectiaLime,
                                label = "TIPO",
                                value = typeLabel
                            )
                            Surface(
                                modifier = Modifier.weight(1f).heightIn(min = 96.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = DarkSurface,
                                border = BorderStroke(1.dp, if (equipmentNames.isNotEmpty()) CalorieOrange.copy(alpha = 0.45f) else DarkBorder)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FitnessCenter,
                                            contentDescription = null,
                                            tint = CalorieOrange,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "IMPLEMENTOS",
                                            fontFamily = Exo2,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = TextMuted,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                    if (equipmentNames.isEmpty()) {
                                        Text(
                                            text = "Peso corporal",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            equipmentNames.forEach { eqName ->
                                                val eqId = exercise.equipment.find { it.name.equals(eqName, ignoreCase = true) }?.id
                                                Surface(
                                                    onClick = { CatalogInfoController.openEquipment(eqName, eqId) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = CalorieOrange.copy(alpha = 0.14f),
                                                    border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.45f))
                                                ) {
                                                    Text(
                                                        text = eqName,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = TextPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        maxLines = 1,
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

                    // 4. PANEL DE MÚSCULOS SECUNDARIOS / SINÉRGICOS (si existen)
                    if (secondaryMuscles.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = DarkSurface,
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Hub,
                                        contentDescription = null,
                                        tint = CianTech,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "MÚSCULOS SECUNDARIOS / SINÉRGICOS",
                                        fontFamily = Exo2,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = CianTech,
                                        letterSpacing = 0.8.sp
                                    )
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(secondaryMuscles) { mName ->
                                        val mId = exercise.secondary_muscles.find { it.name.equals(mName, ignoreCase = true) }?.id
                                        Surface(
                                            onClick = { CatalogInfoController.openMuscle(mName, mId) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = DarkSurfaceVariant,
                                            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = mName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. PANEL DE INSTRUCCIONES PASO A PASO (controlado por plan)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = DarkSurface,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.FormatListNumbered,
                                    contentDescription = null,
                                    tint = CianTech,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "INSTRUCCIONES PASO A PASO",
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = CianTech,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            if (!features.allowInstructions) {
                                LockedFeatureBanner(
                                    message = "Las instrucciones paso a paso no están habilitadas en ${subscription.planName}."
                                )
                            } else if (parsedSteps.isNotEmpty()) {
                                parsedSteps.forEachIndexed { idx, stepText ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = DarkSurfaceVariant.copy(alpha = 0.65f),
                                        border = BorderStroke(0.8.dp, DarkBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = KynectiaLime,
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "${idx + 1}",
                                                        color = Blanco,
                                                        fontWeight = FontWeight.Black,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stepText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary,
                                                lineHeight = 20.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Sigue el rango de movimiento controlado respetando la técnica biomecánica adecuada.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    // 6. PANEL DE RECOMENDACIONES DE SEGURIDAD Y TIPS (controlado por plan)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (features.allowSafetyRecommendations) Color(0x1CF59E0B) else DarkSurface,
                        border = BorderStroke(
                            1.dp,
                            if (features.allowSafetyRecommendations) CalorieOrange.copy(alpha = 0.45f) else DarkBorder
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = CalorieOrange,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "RECOMENDACIONES DE SEGURIDAD Y TIPS",
                                    fontFamily = Exo2,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = CalorieOrange,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            if (!features.allowSafetyRecommendations) {
                                LockedFeatureBanner(
                                    message = "Las recomendaciones de seguridad y tips posturales están disponibles en planes superiores."
                                )
                            } else if (parsedSafetyTips.isNotEmpty()) {
                                parsedSafetyTips.forEach { tip ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = CalorieOrange,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(15.dp)
                                        )
                                        Text(
                                            text = tip,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                            lineHeight = 20.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Mantén la columna neutra, el core activado y controla cada fase del movimiento.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun ExerciseGridMetricPanel(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    accentColor: Color,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .heightIn(min = 96.dp)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, if (onClick != null) accentColor.copy(alpha = 0.45f) else DarkBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    fontFamily = Exo2,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = TextMuted,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LockedFeatureBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = DarkSurfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, CalorieOrange.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = CalorieOrange,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
