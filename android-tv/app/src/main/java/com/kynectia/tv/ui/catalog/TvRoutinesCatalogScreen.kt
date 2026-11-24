package com.kynectia.tv.ui.catalog

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.WorkoutRoutine
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.common.TvBrandLogo
import com.kynectia.tv.ui.workout.TvRemoteActionButton

@Composable
fun TvRoutinesCatalogScreen(
    routines: List<WorkoutRoutine>,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean = false,
    lastConnectedAccount: String? = null,
    offlineWarning: String? = null,
    showSignOutDialog: Boolean = false,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    onFilterChange: (category: String?, difficulty: String?) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit = {},
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onDismissOfflineWarning: () -> Unit = {},
    onPromptSignOut: () -> Unit = {},
    onConfirmSignOut: () -> Unit = {},
    onDismissSignOut: () -> Unit = {}
) {
    var activeRoutine by remember(routines) {
        mutableStateOf(routines.firstOrNull())
    }

    val filterOptions = remember {
        listOf(
            "Todas" to (null to null),
            "Mis Rutinas" to ("Mis Rutinas" to null),
            "Fuerza" to ("Fuerza" to null),
            "Tren Inferior" to ("Tren Inferior" to null),
            "Full Body" to ("Full Body" to null),
            "Principiante" to (null to "beginner"),
            "Intermedio" to (null to "intermediate"),
            "Avanzado" to (null to "advanced")
        )
    }

    val firstCardFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(350)
        try {
            firstCardFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (orientationMode.isVerticalLayout) {
            TvRoutinesCatalogVerticalContent(
                routines = routines,
                activeRoutine = activeRoutine,
                selectedCategory = selectedCategory,
                selectedDifficulty = selectedDifficulty,
                isOffline = isOffline,
                isPaired = isPaired,
                lastConnectedAccount = lastConnectedAccount,
                filterOptions = filterOptions,
                firstCardFocusRequester = firstCardFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = onStartRoutine,
                onOpenPairing = onOpenPairing,
                onOpenCompanionStandby = onOpenCompanionStandby,
                onRotateScreen = onRotateScreen,
                onToggleSound = onToggleSound,
                onPromptSignOut = onPromptSignOut,
                isSoundEnabled = isSoundEnabled
            )
        } else {
            TvRoutinesCatalogHorizontalContent(
                routines = routines,
                activeRoutine = activeRoutine,
                selectedCategory = selectedCategory,
                selectedDifficulty = selectedDifficulty,
                isOffline = isOffline,
                isPaired = isPaired,
                lastConnectedAccount = lastConnectedAccount,
                filterOptions = filterOptions,
                firstCardFocusRequester = firstCardFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = onStartRoutine,
                onOpenPairing = onOpenPairing,
                onOpenCompanionStandby = onOpenCompanionStandby,
                onRotateScreen = onRotateScreen,
                onToggleSound = onToggleSound,
                onPromptSignOut = onPromptSignOut,
                isSoundEnabled = isSoundEnabled
            )
        }

        // AVISO MODAL DE MODO OFFLINE / SIN CONEXIÓN
        if (!offlineWarning.isNullOrBlank()) {
            TvOfflineWarningDialog(
                message = offlineWarning,
                onDismiss = onDismissOfflineWarning
            )
        }

        // DIÁLOGO MODAL DE CONFIRMACIÓN PARA CERRAR SESIÓN
        if (showSignOutDialog) {
            TvSignOutConfirmationDialog(
                accountName = lastConnectedAccount ?: "tu cuenta",
                onConfirm = onConfirmSignOut,
                onDismiss = onDismissSignOut
            )
        }
    }
}

/**
 * DISEÑO RESPONSIVO PARA ORIENTACIÓN VERTICAL (9:16)
 */
@Composable
private fun TvRoutinesCatalogVerticalContent(
    routines: List<WorkoutRoutine>,
    activeRoutine: WorkoutRoutine?,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean,
    lastConnectedAccount: String?,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    firstCardFocusRequester: FocusRequester,
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onPromptSignOut: () -> Unit,
    isSoundEnabled: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // 1. TOP HEADER VERTICAL
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvBrandLogo(
                size = 32.dp,
                showText = true,
                subtitle = "SALA VERTICAL"
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Smartphone,
                        label = "Modo Monitor",
                        onClick = onOpenCompanionStandby
                    )
                } else {
                    TvRemoteActionButton(
                        icon = Icons.Default.Tv,
                        label = "Iniciar Sesión",
                        onClick = onOpenPairing
                    )
                }

                TvRemoteActionButton(
                    icon = Icons.Default.ScreenRotation,
                    label = "Girar",
                    onClick = onRotateScreen
                )

                TvRemoteActionButton(
                    icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    label = if (isSoundEnabled) "Audio" else "Silencio",
                    onClick = onToggleSound
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.ExitToApp,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        onClick = onPromptSignOut
                    )
                }
            }
        }

        // 2. BADGE DE CONEXIÓN + ÚLTIMA CUENTA CONECTADA
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badgeColor = when {
                isOffline -> KynectiaOrange
                isPaired -> KynectiaLime
                else -> CianTech
            }
            val badgeBg = when {
                isOffline -> Color(0x33FF5E3A)
                isPaired -> Color(0x339FE800)
                else -> Color(0x3300E0FF)
            }
            val badgeText = when {
                isOffline -> "MODO LOCAL / OFFLINE"
                isPaired -> "CUENTA VINCULADA"
                else -> "CONECTADO A LA RED"
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = badgeBg,
                border = BorderStroke(1.dp, badgeColor)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DarkSurfaceVariant,
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        tint = if (isPaired) KynectiaLime else CianTech,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Cuenta: ${lastConnectedAccount ?: "Justo Maldonado"}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
            }
        }

        // 3. CHIPS DE FILTRO (LAZYROW HORIZONTAL - NO DESBORDA)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filterOptions) { (label, pair) ->
                val (cat, diff) = pair
                val isSelected = selectedCategory == cat && selectedDifficulty == diff
                TvFilterChip(
                    label = label,
                    isSelected = isSelected,
                    onClick = { onFilterChange(cat, diff) }
                )
            }
        }

        // 4. TARJETA DESTACADA DE LA RUTINA SELECCIONADA CON DESGLOSE Y BOTÓN DE INICIO
        val routine = activeRoutine
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.35f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.5.dp, DarkBorder)
        ) {
            if (routine != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0x3300E0FF),
                                border = BorderStroke(1.dp, CianTech)
                            ) {
                                Text(
                                    text = routine.category.uppercase(),
                                    color = CianTech,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = null,
                                    tint = CianTech,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${routine.estimated_duration_minutes} min",
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = routine.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = routine.description ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "SECUENCIA DE EJERCICIOS (${routine.exercises.size})",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = CianTech,
                            letterSpacing = 1.sp
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(routine.exercises) { idx, ex ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = DarkSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${idx + 1} ${ex.exercise_name ?: "Ejercicio"}",
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ex.sets}x${ex.reps} • ${ex.recommended_weight_kg?.toInt() ?: 0}kg",
                                            fontWeight = FontWeight.Bold,
                                            color = KynectiaLime,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "INICIAR ENTRENAMIENTO EN TV",
                        isPrimary = true,
                        onClick = { onStartRoutine(routine) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Selecciona una rutina para ver el desglose",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 5. LISTADO DE OTRAS RUTINAS DISPONIBLES
        Text(
            text = "EXPLORAR OTRAS RUTINAS (${routines.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            color = TextSecondary,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(routines) { index, r ->
                TvRoutineCompactVerticalCard(
                    routine = r,
                    isSelected = activeRoutine?.id == r.id,
                    onFocused = { onRoutineFocused(r) },
                    onActionClick = { onStartRoutine(r) },
                    modifier = if (index == 0) Modifier.focusRequester(firstCardFocusRequester) else Modifier
                )
            }
        }
    }
}

/**
 * DISEÑO RESPONSIVO PARA ORIENTACIÓN HORIZONTAL (16:9)
 */
@Composable
private fun TvRoutinesCatalogHorizontalContent(
    routines: List<WorkoutRoutine>,
    activeRoutine: WorkoutRoutine?,
    selectedCategory: String?,
    selectedDifficulty: String?,
    isOffline: Boolean,
    isPaired: Boolean,
    lastConnectedAccount: String?,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    firstCardFocusRequester: FocusRequester,
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenCompanionStandby: () -> Unit,
    onRotateScreen: () -> Unit,
    onToggleSound: () -> Unit,
    onPromptSignOut: () -> Unit,
    isSoundEnabled: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        // TOP HEADER BAR HORIZONTAL
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TvBrandLogo(
                    size = 42.dp,
                    showText = true,
                    subtitle = "ENTRENADOR AUTÓNOMO TV"
                )

                Spacer(modifier = Modifier.width(16.dp))

                // Offline / Online / Paired Badge
                val badgeColor = when {
                    isOffline -> KynectiaOrange
                    isPaired -> KynectiaLime
                    else -> CianTech
                }
                val badgeBg = when {
                    isOffline -> Color(0x33FF5E3A)
                    isPaired -> Color(0x339FE800)
                    else -> Color(0x3300E0FF)
                }
                val badgeText = when {
                    isOffline -> "MODO LOCAL / SIN CONEXIÓN"
                    isPaired -> "CUENTA VINCULADA"
                    else -> "CONECTADO A LA RED"
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = badgeBg,
                    border = BorderStroke(1.dp, badgeColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(badgeColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Última cuenta conectada
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = DarkSurfaceVariant,
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = if (isPaired) KynectiaLime else CianTech,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Cuenta: ${lastConnectedAccount ?: "Justo Maldonado"}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Remote Actions
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Smartphone,
                        label = "Modo Monitor",
                        onClick = onOpenCompanionStandby
                    )
                } else {
                    TvRemoteActionButton(
                        icon = Icons.Default.Tv,
                        label = "Iniciar Sesión",
                        onClick = onOpenPairing
                    )
                }

                TvRemoteActionButton(
                    icon = Icons.Default.ScreenRotation,
                    label = "Girar",
                    onClick = onRotateScreen
                )

                TvRemoteActionButton(
                    icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    label = if (isSoundEnabled) "Audio" else "Silencio",
                    onClick = onToggleSound
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.ExitToApp,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        onClick = onPromptSignOut
                    )
                }
            }
        }

        // CATEGORY CHIPS ROW
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            filterOptions.forEach { (label, pair) ->
                val (cat, diff) = pair
                val isSelected = selectedCategory == cat && selectedDifficulty == diff
                TvFilterChip(
                    label = label,
                    isSelected = isSelected,
                    onClick = { onFilterChange(cat, diff) }
                )
            }
        }

        // MAIN CONTENT AREA: List of routines (Left) + Detail Preview (Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // LEFT COLUMN: Routine Cards List
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
            ) {
                if (routines.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No se encontraron rutinas para este filtro",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(routines) { index, routine ->
                            TvRoutineCard(
                                routine = routine,
                                isSelected = activeRoutine?.id == routine.id,
                                onFocused = { onRoutineFocused(routine) },
                                onActionClick = { onStartRoutine(routine) },
                                modifier = if (index == 0) Modifier.focusRequester(firstCardFocusRequester) else Modifier
                            )
                        }
                    }
                }
            }

            // RIGHT COLUMN: Selected Routine Deep Breakdown & Play Button
            Card(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.5.dp, DarkBorder)
            ) {
                val routine = activeRoutine
                if (routine != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            // Goal Badge and Duration
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x3300E0FF),
                                    border = BorderStroke(1.dp, CianTech)
                                ) {
                                    Text(
                                        text = routine.category.uppercase(),
                                        color = CianTech,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = CianTech,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${routine.estimated_duration_minutes} min",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = routine.name,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = routine.description ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "SECUENCIA DE EJERCICIOS (${routine.exercises.size})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = CianTech,
                                letterSpacing = 1.sp
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(routine.exercises) { index, ex ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = DarkSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = "#${index + 1}",
                                                    fontWeight = FontWeight.Black,
                                                    color = CianTech,
                                                    fontSize = 12.sp
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = ex.exercise_name ?: "Ejercicio",
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "${ex.sets}x${ex.reps} • ${ex.recommended_weight_kg?.toInt() ?: 0}kg",
                                                fontWeight = FontWeight.Bold,
                                                color = KynectiaLime,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Big Play / Start Workout on TV Button
                        TvRemoteActionButton(
                            icon = Icons.Default.PlayArrow,
                            label = "INICIAR ENTRENAMIENTO EN TV",
                            isPrimary = true,
                            onClick = { onStartRoutine(routine) }
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Selecciona una rutina para ver el desglose",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

/**
 * DIÁLOGO MODAL INFORMATIVO AL QUERER VINCULAR SIN CONEXIÓN
 */
@Composable
fun TvOfflineWarningDialog(
    message: String,
    onDismiss: () -> Unit
) {
    val dismissFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try {
            dismissFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .padding(24.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(2.dp, KynectiaOrange)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x33FF5E3A),
                    border = BorderStroke(1.5.dp, KynectiaOrange),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = KynectiaOrange,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Sin Conexión con el Servidor",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                TvRemoteActionButton(
                    icon = Icons.Default.Check,
                    label = "CONTINUAR EN MODO OFFLINE",
                    isPrimary = true,
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(dismissFocusRequester)
                        .fillMaxWidth()
                        .height(46.dp)
                )
            }
        }
    }
}

/**
 * DIÁLOGO MODAL DE CONFIRMACIÓN PARA CERRAR SESIÓN DE LA CUENTA
 */
@Composable
fun TvSignOutConfirmationDialog(
    accountName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cancelFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try {
            cancelFocusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .padding(24.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(2.dp, Color(0xFFEF4444))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x33EF4444),
                    border = BorderStroke(1.5.dp, Color(0xFFEF4444)),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.ExitToApp,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "¿Cerrar Sesión de $accountName?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Se desvinculará esta pantalla TV de tu cuenta móvil. Para volver a iniciar sesión deberás escanear nuevamente el código QR desde tu app móvil.\n\nPuedes seguir entrenando en la TV sin desvincularla simplemente iniciando cualquier rutina.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Check,
                        label = "CONTINUAR CONECTADO",
                        isPrimary = true,
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1.3f)
                            .focusRequester(cancelFocusRequester)
                            .height(46.dp)
                    )

                    TvRemoteActionButton(
                        icon = Icons.Default.ExitToApp,
                        label = "CERRAR SESIÓN",
                        contentColor = KynectiaOrange,
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TvFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1.0f,
        animationSpec = tween(150),
        label = "chip_scale"
    )

    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> KynectiaLime
            isFocused -> Color(0xFF223610)
            else -> DarkSurface
        },
        label = "chip_bg"
    )

    val textColor by animateColorAsState(
        targetValue = when {
            isSelected -> Color(0xFF0D1117)
            isFocused -> KynectiaLime
            else -> TextSecondary
        },
        label = "chip_text"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> KynectiaLime
            isSelected -> KynectiaLime
            else -> DarkBorder
        },
        label = "chip_border"
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused || isSelected) 2.dp else 1.dp, borderColor),
        modifier = Modifier
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Black else FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun TvRoutineCard(
    routine: WorkoutRoutine,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.03f else 1.0f,
        animationSpec = tween(160),
        label = "card_scale"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> KynectiaLime
            isSelected -> Color(0xFF72A700)
            else -> DarkBorder
        },
        label = "card_border"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable {
                onFocused()
                onActionClick()
            },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (isFocused) 2.5.dp else if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 110.dp, height = 75.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurfaceVariant)
            ) {
                AsyncImage(
                    model = routine.cover_image_url ?: "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=800",
                    contentDescription = routine.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xAA000000))
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val diffLabel = when (routine.difficulty_level.lowercase()) {
                        "beginner" -> "Principiante"
                        "advanced" -> "Avanzado"
                        else -> "Intermedio"
                    }
                    val diffColor = when (routine.difficulty_level.lowercase()) {
                        "beginner" -> Color(0xFF10B981)
                        "advanced" -> KynectiaOrange
                        else -> Color(0xFFF59E0B)
                    }

                    Text(
                        text = diffLabel.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = diffColor
                    )

                    Text(
                        text = "•",
                        fontSize = 10.sp,
                        color = TextMuted
                    )

                    Text(
                        text = "${routine.exercises.size} ejercicios",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) KynectiaLime else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = routine.goal,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Icon(
                imageVector = Icons.Default.PlayCircle,
                contentDescription = null,
                tint = if (isFocused) KynectiaLime else TextMuted,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

/**
 * TARJETA COMPACTA PARA LA LISTA DE RUTINAS EN MODO VERTICAL
 */
@Composable
fun TvRoutineCompactVerticalCard(
    routine: WorkoutRoutine,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.02f else 1.0f,
        animationSpec = tween(150),
        label = "vcard_scale"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> KynectiaLime
            isSelected -> Color(0xFF72A700)
            else -> DarkBorder
        },
        label = "vcard_border"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable {
                onFocused()
                onActionClick()
            },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(if (isFocused) 2.dp else if (isSelected) 1.dp else 0.5.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkSurfaceVariant)
            ) {
                AsyncImage(
                    model = routine.cover_image_url ?: "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=800",
                    contentDescription = routine.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) KynectiaLime else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${routine.exercises.size} ejercicios",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                    Text(text = "•", fontSize = 10.sp, color = TextMuted)
                    Text(
                        text = "${routine.estimated_duration_minutes} min",
                        fontSize = 10.sp,
                        color = CianTech
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.Default.PlayCircle,
                contentDescription = null,
                tint = if (isFocused) KynectiaLime else TextMuted,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
