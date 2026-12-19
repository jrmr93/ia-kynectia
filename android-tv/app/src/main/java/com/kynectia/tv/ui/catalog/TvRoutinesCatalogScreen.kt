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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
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
import androidx.compose.ui.focus.focusProperties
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
    activeSessionRoutine: WorkoutRoutine? = null,
    blockedRoutineAttempt: WorkoutRoutine? = null,
    showHistory: Boolean = false,
    historyItems: List<com.kynectia.tv.data.TvWorkoutHistoryItem> = emptyList(),
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    onFilterChange: (category: String?, difficulty: String?) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveSession: () -> Unit = {},
    onDismissBlockedDialog: () -> Unit = {},
    onCancelAndStartNew: (WorkoutRoutine) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onCloseHistory: () -> Unit = {},
    onDeleteSession: (Int) -> Unit = {},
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
                activeSessionRoutine = activeSessionRoutine,
                filterOptions = filterOptions,
                firstCardFocusRequester = firstCardFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = onStartRoutine,
                onResumeActiveSession = onResumeActiveSession,
                onOpenHistory = onOpenHistory,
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
                activeSessionRoutine = activeSessionRoutine,
                filterOptions = filterOptions,
                firstCardFocusRequester = firstCardFocusRequester,
                onFilterChange = onFilterChange,
                onRoutineFocused = { activeRoutine = it },
                onStartRoutine = onStartRoutine,
                onResumeActiveSession = onResumeActiveSession,
                onOpenHistory = onOpenHistory,
                onOpenPairing = onOpenPairing,
                onOpenCompanionStandby = onOpenCompanionStandby,
                onRotateScreen = onRotateScreen,
                onToggleSound = onToggleSound,
                onPromptSignOut = onPromptSignOut,
                isSoundEnabled = isSoundEnabled
            )
        }

        // BLOQUEO: NO SE PUEDE SELECCIONAR OTRA RUTINA SI HAY UNA EN CURSO
        if (blockedRoutineAttempt != null) {
            TvBlockedSessionDialog(
                activeRoutineName = activeSessionRoutine?.name ?: "Rutina en curso",
                attemptedRoutineName = blockedRoutineAttempt.name,
                onResume = onResumeActiveSession,
                onCancelAttempt = onDismissBlockedDialog,
                onFinishAndStartNew = { onCancelAndStartNew(blockedRoutineAttempt) }
            )
        }

        // HISTORIAL DE SESIONES EN PANTALLA TV
        if (showHistory) {
            TvWorkoutHistoryDialog(
                historyItems = historyItems,
                onClose = onCloseHistory,
                onDeleteSession = onDeleteSession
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
    activeSessionRoutine: WorkoutRoutine? = null,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    firstCardFocusRequester: FocusRequester,
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveSession: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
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
        // 1. TOP HEADER VERTICAL (Logo + Cuenta en Fila 1, Acciones limpias en Fila 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvBrandLogo(
                size = 32.dp,
                showText = true,
                subtitle = "SALA VERTICAL"
            )

            val statusDotColor = when {
                isOffline -> KynectiaOrange
                isPaired -> SuccessGreen
                else -> CianTech
            }
            val accountLabel = lastConnectedAccount ?: if (isPaired) "Cuenta vinculada" else "Modo local"

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkSurfaceVariant,
                border = BorderStroke(1.dp, statusDotColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = accountLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp)
                    )
                }
            }
        }

        // 2. BARRA DE ACCIONES VERTICAL (5 botones compactos bien distribuidos sin desbordarse)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvRemoteActionButton(
                icon = Icons.Default.DateRange,
                label = "Historial",
                onClick = onOpenHistory,
                compact = true,
                modifier = Modifier.weight(1f)
            )

            if (isPaired) {
                TvRemoteActionButton(
                    icon = Icons.Default.Smartphone,
                    label = "Monitor",
                    onClick = onOpenCompanionStandby,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            } else {
                TvRemoteActionButton(
                    icon = Icons.Default.Tv,
                    label = "Vincular",
                    onClick = onOpenPairing,
                    isPrimary = true,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
            }

            TvRemoteActionButton(
                icon = Icons.Default.ScreenRotation,
                label = "Girar",
                onClick = onRotateScreen,
                compact = true,
                modifier = Modifier.weight(0.85f)
            )

            TvRemoteActionButton(
                icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                label = if (isSoundEnabled) "Audio" else "Mute",
                onClick = onToggleSound,
                compact = true,
                modifier = Modifier.weight(0.85f)
            )

            if (isPaired) {
                TvRemoteActionButton(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    label = "Salir",
                    contentColor = KynectiaOrange,
                    onClick = onPromptSignOut,
                    compact = true,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }

        // BANNER DE SESIÓN EN CURSO (MODO VERTICAL)
        if (activeSessionRoutine != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0x1F00E0FF),
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(KynectiaLime)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "SESIÓN ACTIVA EN CURSO",
                                color = KynectiaLime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = activeSessionRoutine.name,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "Reanudar",
                        isPrimary = true,
                        onClick = onResumeActiveSession,
                        modifier = Modifier.height(38.dp)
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
    activeSessionRoutine: WorkoutRoutine? = null,
    filterOptions: List<Pair<String, Pair<String?, String?>>>,
    firstCardFocusRequester: FocusRequester,
    onFilterChange: (String?, String?) -> Unit,
    onRoutineFocused: (WorkoutRoutine) -> Unit,
    onStartRoutine: (WorkoutRoutine) -> Unit,
    onResumeActiveSession: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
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
        // TOP HEADER BAR HORIZONTAL (diseño limpio sin desbordamientos en 960dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                TvBrandLogo(
                    size = 40.dp,
                    showText = true,
                    subtitle = "ENTRENADOR TV"
                )

                Spacer(modifier = Modifier.width(14.dp))

                // Chip unificado de estado + cuenta conectada (evita desbordamiento de 2 badges redundantes)
                val statusColor = when {
                    isOffline -> KynectiaOrange
                    isPaired -> SuccessGreen
                    else -> CianTech
                }
                val statusBg = when {
                    isOffline -> Color(0x22FF5722)
                    isPaired -> Color(0x1F00E5A3)
                    else -> Color(0x1F00E0FF)
                }
                val statusLabel = when {
                    isOffline -> "SIN CONEXIÓN"
                    isPaired -> "VINCULADA"
                    else -> "EN LÍNEA"
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = statusBg,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = statusColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(12.dp)
                                .background(DarkBorder)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = lastConnectedAccount ?: "Atleta",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 155.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Barra de acciones derecha (todos los botones visibles y alineados a la misma altura)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvRemoteActionButton(
                    icon = Icons.Default.DateRange,
                    label = "Historial",
                    onClick = onOpenHistory
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.Default.Smartphone,
                        label = "Monitor",
                        onClick = onOpenCompanionStandby
                    )
                } else {
                    TvRemoteActionButton(
                        icon = Icons.Default.Tv,
                        label = "Vincular",
                        isPrimary = true,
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
                    label = if (isSoundEnabled) "Audio" else "Mute",
                    onClick = onToggleSound
                )

                if (isPaired) {
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        label = "Salir",
                        contentColor = KynectiaOrange,
                        onClick = onPromptSignOut
                    )
                }
            }
        }

        // BANNER DE SESIÓN EN CURSO (MODO HORIZONTAL)
        if (activeSessionRoutine != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x1F00E0FF),
                border = BorderStroke(1.5.dp, CianTech),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(CianTech)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "SESIÓN ACTIVA EN CURSO",
                                color = CianTech,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = activeSessionRoutine.name,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "REANUDAR ENTRENAMIENTO",
                        isPrimary = true,
                        onClick = onResumeActiveSession
                    )
                }
            }
        }

        // CATEGORY CHIPS ROW (desplazable horizontalmente para cero desbordamiento)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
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

                        // Big Play / Start Workout on TV Button (ancho completo y prominente)
                        TvRemoteActionButton(
                            icon = Icons.Default.PlayArrow,
                            label = "INICIAR ENTRENAMIENTO EN TV",
                            isPrimary = true,
                            onClick = { onStartRoutine(routine) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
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
                            Icons.AutoMirrored.Filled.ExitToApp,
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
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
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
            isSelected -> AzulElectrico
            isFocused -> Color(0xFF102A45)
            else -> DarkSurface
        },
        label = "chip_bg"
    )

    val textColor by animateColorAsState(
        targetValue = when {
            isSelected -> Blanco
            isFocused -> CianTech
            else -> TextSecondary
        },
        label = "chip_text"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> CianTech
            isSelected -> CianTech.copy(alpha = 0.7f)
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
            isFocused -> CianTech
            isSelected -> AzulElectrico.copy(alpha = 0.75f)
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
            isFocused -> CianTech
            isSelected -> AzulElectrico.copy(alpha = 0.75f)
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

@Composable
fun TvBlockedSessionDialog(
    activeRoutineName: String,
    attemptedRoutineName: String,
    onResume: () -> Unit,
    onCancelAttempt: () -> Unit,
    onFinishAndStartNew: () -> Unit
) {
    val resumeFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try { resumeFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD000000))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .width(520.dp)
                .padding(16.dp),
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
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = KynectiaOrange,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Sesión Activa en Curso",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Actualmente tienes la rutina '$activeRoutineName' en curso. No puedes iniciar '$attemptedRoutineName' mientras exista una sesión activa.\n\nPuedes reanudar tu entrenamiento actual o descartarlo para iniciar la nueva rutina.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.PlayArrow,
                        label = "REANUDAR SESIÓN EN CURSO",
                        isPrimary = true,
                        onClick = onResume,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(resumeFocusRequester)
                            .height(46.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvRemoteActionButton(
                            icon = Icons.Default.Close,
                            label = "Cancelar Intento",
                            onClick = onCancelAttempt,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        )

                        TvRemoteActionButton(
                            icon = Icons.Default.Refresh,
                            label = "Iniciar Nueva",
                            contentColor = KynectiaOrange,
                            onClick = onFinishAndStartNew,
                            modifier = Modifier
                                .weight(1.2f)
                                .height(44.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvWorkoutHistoryDialog(
    historyItems: List<com.kynectia.tv.data.TvWorkoutHistoryItem>,
    onClose: () -> Unit,
    onDeleteSession: (Int) -> Unit = {}
) {
    val closeFocusRequester = remember { FocusRequester() }
    val firstDeleteFocusRequester = remember { FocusRequester() }
    var sessionToDelete by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try { closeFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE000000))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .fillMaxHeight(0.90f)
                .padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.5.dp, CianTech)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "HISTORIAL DE ENTRENAMIENTOS",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary
                            )
                            Text(
                                text = "${historyItems.size} sesiones registradas",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }

                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = "Cerrar",
                        onClick = onClose,
                        modifier = Modifier
                            .focusRequester(closeFocusRequester)
                            .focusProperties {
                                down = firstDeleteFocusRequester
                            }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (historyItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No hay sesiones de entrenamiento registradas aún en tu cuenta.",
                            color = TextMuted,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(historyItems) { index, item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = DarkSurfaceVariant,
                                border = BorderStroke(1.dp, DarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    // Cabecera de la sesión con carátula e info
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (!item.cover_image_url.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = item.cover_image_url,
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .clip(RoundedCornerShape(8.dp)),
                                                    contentScale = ContentScale.Crop
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                            } else {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = Color(0xFF1B2838),
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.FitnessCenter,
                                                            contentDescription = null,
                                                            tint = CianTech,
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                            }

                                            Column {
                                                Text(
                                                    text = item.routine_name,
                                                    fontWeight = FontWeight.Black,
                                                    color = KynectiaLime,
                                                    fontSize = 16.sp
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = formatTvDateTimeString(item.started_at),
                                                        fontSize = 12.sp,
                                                        color = TextSecondary
                                                    )
                                                    Text(
                                                        text = "•",
                                                        fontSize = 12.sp,
                                                        color = TextMuted
                                                    )
                                                    Text(
                                                        text = if (item.source == "tv") "Android TV" else "App Móvil",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = CianTech
                                                    )
                                                }
                                            }
                                        }

                                        // Botón Borrar Sesión
                                        TvRemoteActionButton(
                                            icon = Icons.Default.Delete,
                                            label = "Borrar",
                                            contentColor = Color(0xFFFF5252),
                                            onClick = { sessionToDelete = item.id },
                                            modifier = if (index == 0) {
                                                Modifier
                                                    .focusRequester(firstDeleteFocusRequester)
                                                    .focusProperties { up = closeFocusRequester }
                                            } else Modifier
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    // Métricas de la sesión
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        val mins = item.duration_seconds / 60
                                        val secs = item.duration_seconds % 60
                                        Text(
                                            text = "⏱ ${String.format(java.util.Locale.US, "%02d:%02d", mins, secs)}",
                                            fontSize = 12.sp,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "⚖ ${String.format(java.util.Locale.US, "%.1f", item.total_volume_kg)} kg",
                                            fontSize = 12.sp,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "✓ ${item.total_sets_completed} series",
                                            fontSize = 12.sp,
                                            color = TextPrimary
                                        )
                                        val totalExercises = if (item.total_exercises_completed > 0) item.total_exercises_completed else (if (item.exercises.isNotEmpty()) item.exercises.size else 1)
                                        Text(
                                            text = "🏋 $totalExercises ejercicios",
                                            fontSize = 12.sp,
                                            color = KynectiaLime
                                        )
                                    }

                                    // Desglose de ejercicios y series con imágenes
                                    if (item.exercises.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            item.exercises.forEach { exGroup ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(Color(0xFF131D28))
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                ) {
                                                    if (!exGroup.exerciseImageUrl.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = exGroup.exerciseImageUrl,
                                                            contentDescription = null,
                                                            modifier = Modifier
                                                                .size(32.dp)
                                                                .clip(RoundedCornerShape(4.dp)),
                                                            contentScale = ContentScale.Crop
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = exGroup.exerciseName,
                                                            fontWeight = FontWeight.Bold,
                                                            color = TextPrimary,
                                                            fontSize = 12.sp
                                                        )
                                                        Text(
                                                            text = exGroup.sets.joinToString(" • ") { s ->
                                                                "S${s.set_number}: ${s.weight_kg}kg × ${s.reps}"
                                                            },
                                                            fontSize = 11.sp,
                                                            color = TextMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else if (item.sets.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = item.sets.joinToString(" • ") { "${it.exercise_name}: ${it.weight_kg}kg x ${it.reps}" },
                                            fontSize = 11.sp,
                                            color = TextMuted,
                                            maxLines = 2,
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

        // Modal de confirmación para eliminar sesión
        if (sessionToDelete != null) {
            val confirmFocusRequester = remember { FocusRequester() }
            LaunchedEffect(sessionToDelete) {
                kotlinx.coroutines.delay(100)
                try { confirmFocusRequester.requestFocus() } catch (_: Exception) {}
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .padding(16.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.5.dp, Color(0xFFFF5252))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "¿Eliminar sesión del historial?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Esta acción eliminará de forma permanente los registros de series y pesos de este entrenamiento. ¿Deseas continuar?",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            TvRemoteActionButton(
                                icon = Icons.Default.Delete,
                                label = "Eliminar",
                                contentColor = Color(0xFFFF5252),
                                isPrimary = true,
                                onClick = {
                                    val id = sessionToDelete
                                    if (id != null) {
                                        onDeleteSession(id)
                                    }
                                    sessionToDelete = null
                                },
                                modifier = Modifier.focusRequester(confirmFocusRequester)
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Close,
                                label = "Cancelar",
                                onClick = { sessionToDelete = null }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTvDateTimeString(isoString: String?): String {
    if (isoString.isNullOrBlank()) return ""
    return try {
        val instant = java.time.Instant.parse(isoString)
        val zone = java.time.ZoneId.systemDefault()
        val dt = instant.atZone(zone)
        val formatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        dt.format(formatter)
    } catch (_: Exception) {
        isoString.take(16).replace("T", " ")
    }
}
