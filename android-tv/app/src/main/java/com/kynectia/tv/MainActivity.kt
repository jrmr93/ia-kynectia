package com.kynectia.tv

import android.content.ComponentCallbacks2
import android.os.Bundle
import android.view.KeyEvent
import coil.Coil
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.music.TvKeepAliveService
import com.kynectia.tv.system.TvAutoStartManager
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.TvUiState
import com.kynectia.tv.ui.TvViewModel
import com.kynectia.tv.ui.catalog.TvRoutinesCatalogScreen
import com.kynectia.tv.ui.connected.TvConnectedScreen
import com.kynectia.tv.ui.pairing.TvPairingScreen
import com.kynectia.tv.ui.summary.TvSummaryScreen
import com.kynectia.tv.ui.workout.TvLiveWorkoutScreen
import com.kynectia.tv.ui.common.LocalTvModalController
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvModalOverlayController
import com.kynectia.tv.ui.common.TvModalOverlayHost
import com.kynectia.tv.ui.common.TvPersistentMusicBar
import com.kynectia.tv.ui.common.TvUserDeactivatedScreen

class MainActivity : ComponentActivity() {

    private val viewModel: TvViewModel by viewModels()
    private val modalOverlayController = TvModalOverlayController()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TvAutoStartManager.init(applicationContext)
        if (TvAutoStartManager.isEnabled(applicationContext)) {
            TvKeepAliveService.start(applicationContext)
        }
        setContent {
            KynectiaTvTheme {
                val uiState by viewModel.uiState.collectAsState()
                val orientationMode by viewModel.orientationMode.collectAsState()
                val isSoundEnabled by viewModel.isSoundEnabled.collectAsState()
                val isUserDeactivated by viewModel.isUserDeactivated.collectAsState()

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBackground)
                ) {
                    val contentModifier = when (orientationMode) {
                        TvDisplayOrientation.VERTICAL_90, TvDisplayOrientation.VERTICAL_270 -> {
                            Modifier
                                .align(Alignment.Center)
                                .requiredSize(width = maxHeight, height = maxWidth)
                                .graphicsLayer {
                                    rotationZ = orientationMode.rotationDegrees
                                }
                        }
                        TvDisplayOrientation.HORIZONTAL_REVERSE -> {
                            Modifier
                                .align(Alignment.Center)
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationZ = 180f
                                }
                        }
                        else -> Modifier.fillMaxSize()
                    }

                    CompositionLocalProvider(
                        LocalTvOrientation provides orientationMode,
                        LocalTvModalController provides modalOverlayController
                    ) {
                    val hasOpenModal = modalOverlayController.hasOpenModals || isUserDeactivated
                    Box(modifier = contentModifier) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(DarkBackground)
                                .focusProperties {
                                    canFocus = !hasOpenModal
                                    onEnter = {
                                        if (hasOpenModal) cancelFocusChange()
                                    }
                                }
                        ) {
                            // Indicador discreto en la parte superior con la orientación actual de la pantalla TV
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(TopOrientationStripBg)
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ScreenRotation,
                                    contentDescription = null,
                                    tint = CianTech.copy(alpha = 0.8f),
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Orientación: ${orientationMode.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                color = DarkBackground
                            ) {
                                when (val state = uiState) {
                                is TvUiState.Loading -> {
                                    TvLoadingScreen()
                                }
                                is TvUiState.RoutinesCatalog -> {
                                    TvRoutinesCatalogScreen(
                                        routines = state.routines,
                                        selectedCategory = state.selectedCategory,
                                        selectedDifficulty = state.selectedDifficulty,
                                        isOffline = state.isOffline,
                                        isPaired = state.isPaired,
                                        lastConnectedAccount = state.lastConnectedAccount,
                                        offlineWarning = state.offlineWarning,
                                        showSignOutDialog = state.showSignOutDialog,
                                        activeSessionRoutine = state.activeSessionRoutine,
                                        blockedRoutineAttempt = state.blockedRoutineAttempt,
                                        showHistory = state.showHistory,
                                        historyItems = state.historyItems,
                                        orientationMode = orientationMode,
                                        isSoundEnabled = isSoundEnabled,
                                        onFilterChange = { cat, diff ->
                                            viewModel.openRoutinesCatalog(category = cat, difficulty = diff)
                                        },
                                        onStartRoutine = { routine ->
                                            viewModel.startStandaloneWorkout(routine)
                                        },
                                        onResumeActiveSession = {
                                            viewModel.resumeActiveWorkout()
                                        },
                                        onDismissBlockedDialog = {
                                            viewModel.dismissBlockedRoutineDialog()
                                        },
                                        onCancelAndStartNew = { routine ->
                                            viewModel.cancelActiveWorkoutAndStart(routine)
                                        },
                                        onOpenHistory = {
                                            viewModel.openWorkoutHistory()
                                        },
                                        onCloseHistory = {
                                            viewModel.closeWorkoutHistory()
                                        },
                                        onDeleteSession = { sessionId ->
                                            viewModel.deleteWorkoutSession(sessionId)
                                        },
                                        onDeleteSessions = { sessionIds ->
                                            viewModel.deleteWorkoutSessions(sessionIds)
                                        },
                                        onOpenPairing = {
                                            viewModel.requestPairingFromCatalog()
                                        },
                                        onOpenCompanionStandby = {
                                            viewModel.openConnectedScreen()
                                        },
                                        onRotateScreen = { viewModel.cycleOrientation(this@MainActivity) },
                                        onToggleSound = { viewModel.toggleSound() },
                                        onToggleTheme = { viewModel.toggleThemeMode() },
                                        onDismissOfflineWarning = { viewModel.dismissOfflineWarning() },
                                        onPromptSignOut = { viewModel.promptSignOutDialog() },
                                        onConfirmSignOut = { viewModel.signOut() },
                                        onDismissSignOut = { viewModel.dismissSignOutDialog() }
                                    )
                                }
                                is TvUiState.Pairing -> {
                                    TvPairingScreen(
                                        pinCode = state.pinCode,
                                        qrPayload = state.qrPayload,
                                        isLoading = false,
                                        orientationMode = orientationMode,
                                        isSoundEnabled = isSoundEnabled,
                                        onRefreshCode = { viewModel.forceNewTvSession() },
                                        onRotateScreen = { viewModel.cycleOrientation(this@MainActivity) },
                                        onToggleSound = { viewModel.toggleSound() },
                                        onToggleTheme = { viewModel.toggleThemeMode() },
                                        onOpenCatalog = { viewModel.openLocalMode() }
                                    )
                                }
                                is TvUiState.Connected -> {
                                    TvConnectedScreen(
                                        athleteName = state.athleteName,
                                        pinCode = state.pinCode,
                                        orientationMode = orientationMode,
                                        isSoundEnabled = isSoundEnabled,
                                        onRotateScreen = { viewModel.cycleOrientation(this@MainActivity) },
                                        onToggleSound = { viewModel.toggleSound() },
                                        onOpenCatalog = { viewModel.openRoutinesCatalog() },
                                        onSignOut = { viewModel.signOut() }
                                    )
                                }
                                is TvUiState.LiveWorkout -> {
                                    TvLiveWorkoutScreen(
                                        athleteName = state.athleteName,
                                        state = state.state,
                                        orientationMode = orientationMode,
                                        isSoundEnabled = isSoundEnabled,
                                        isStandalone = state.isStandalone,
                                        onRotateScreen = { viewModel.cycleOrientation(this@MainActivity) },
                                        onToggleSound = { viewModel.toggleSound() },
                                        onTogglePause = { viewModel.toggleWorkoutPause() },
                                        onSkipRest = {
                                            if (state.isStandalone) viewModel.skipStandaloneRest() else viewModel.sendRemoteCommand("SKIP_REST")
                                        },
                                        onNextExercise = { viewModel.nextExercise() },
                                        onPrevExercise = { viewModel.previousExercise() },
                                        onDisconnect = {
                                            if (state.isStandalone) viewModel.exitWorkoutToCatalog() else viewModel.exitCompanionWorkoutToCatalog()
                                        },
                                        onFinishWorkout = {
                                            if (state.isStandalone) viewModel.finishStandaloneWorkout() else viewModel.sendRemoteCommand("FINISH_WORKOUT")
                                        },
                                        onDiscardWorkout = {
                                            if (state.isStandalone) {
                                                viewModel.discardStandaloneWorkout()
                                            } else {
                                                viewModel.sendRemoteCommand("DISCARD_WORKOUT")
                                                viewModel.exitCompanionWorkoutToCatalog()
                                            }
                                        },
                                        onLogSet = {
                                            if (state.isStandalone) viewModel.logStandaloneSet() else viewModel.sendRemoteCommand("LOG_SET")
                                        },
                                        onAddSet = { viewModel.addSetToCurrentExercise() },
                                        onIncreaseWeight = { viewModel.modifyWeight(2.5) },
                                        onDecreaseWeight = { viewModel.modifyWeight(-2.5) },
                                        onIncreaseReps = { viewModel.modifyReps(1) },
                                        onDecreaseReps = { viewModel.modifyReps(-1) },
                                        onIncreaseRest = { viewModel.modifyRestSeconds(15) },
                                        onDecreaseRest = { viewModel.modifyRestSeconds(-15) },
                                        onSelectSet = { setNum -> viewModel.selectSetNumber(setNum) }
                                    )
                                }
                                is TvUiState.Summary -> {
                                    TvSummaryScreen(
                                        athleteName = state.athleteName,
                                        routineName = state.routineName,
                                        summary = state.summary,
                                        orientationMode = orientationMode,
                                        isStandalone = state.isStandalone,
                                        onReturnToPairing = {
                                            if (state.isStandalone) {
                                                viewModel.openRoutinesCatalog()
                                            } else {
                                                viewModel.exitCompanionWorkoutToCatalog()
                                            }
                                        }
                                    )
                                }
                                is TvUiState.Error -> {
                                    TvErrorScreen(
                                        message = state.message,
                                        onRetry = { viewModel.restoreOrInitSession() },
                                        onContinueOffline = { viewModel.openLocalMode() }
                                    )
                                }
                            }
                        }
                            if (uiState !is TvUiState.Loading) {
                                val isTallPortrait = orientationMode == TvDisplayOrientation.VERTICAL_90 ||
                                    orientationMode == TvDisplayOrientation.VERTICAL_270
                                TvPersistentMusicBar(isCompact = isTallPortrait)
                            }
                        }

                        // MODALES Y PANELES ORIENTADOS (Historial, Música, Instrucciones, Confirmaciones)
                        TvModalOverlayHost(controller = modalOverlayController)

                        // PANTALLA DE BLOQUEO EN TIEMPO REAL SI EL USUARIO ESTÁ DESACTIVADO (TAMBIÉN ROTADA)
                        if (isUserDeactivated) {
                            val athleteName = when (val s = uiState) {
                                is TvUiState.RoutinesCatalog -> s.lastConnectedAccount ?: "Atleta"
                                is TvUiState.Connected -> s.athleteName
                                is TvUiState.LiveWorkout -> s.athleteName
                                is TvUiState.Summary -> s.athleteName
                                else -> "Atleta Kynectia"
                            }
                            TvUserDeactivatedScreen(
                                athleteName = athleteName,
                                onSignOut = { viewModel.signOut() }
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
        // Liberar caché de imágenes en RAM al pasar a segundo plano (p. ej. al abrir Spotify TV)
        // para que Android TV no cierre el proceso de Kynectia TV por falta de memoria.
        try {
            Coil.imageLoader(applicationContext).memoryCache?.clear()
        } catch (_: Exception) {}
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            try {
                Coil.imageLoader(applicationContext).memoryCache?.clear()
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        if (isFinishing && !TvAutoStartManager.isEnabled(applicationContext)) {
            TvKeepAliveService.stop(applicationContext)
        }
        super.onDestroy()
    }

    /**
     * Gestión del control remoto de Android TV:
     * La navegación se realiza desplazándose con el D-Pad (arriba, abajo, izquierda, derecha)
     * y seleccionando con el botón central OK (DPAD_CENTER / ENTER).
     * El botón ATRÁS permite regresar o cancelar modales.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        var effectiveEvent = event
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            val remappedCode = when (viewModel.orientationMode.value) {
                TvDisplayOrientation.HORIZONTAL_REVERSE -> {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> KeyEvent.KEYCODE_DPAD_DOWN
                        KeyEvent.KEYCODE_DPAD_DOWN -> KeyEvent.KEYCODE_DPAD_UP
                        KeyEvent.KEYCODE_DPAD_LEFT -> KeyEvent.KEYCODE_DPAD_RIGHT
                        KeyEvent.KEYCODE_DPAD_RIGHT -> KeyEvent.KEYCODE_DPAD_LEFT
                        else -> null
                    }
                }
                TvDisplayOrientation.VERTICAL_90 -> {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> KeyEvent.KEYCODE_DPAD_RIGHT
                        KeyEvent.KEYCODE_DPAD_DOWN -> KeyEvent.KEYCODE_DPAD_LEFT
                        KeyEvent.KEYCODE_DPAD_LEFT -> KeyEvent.KEYCODE_DPAD_UP
                        KeyEvent.KEYCODE_DPAD_RIGHT -> KeyEvent.KEYCODE_DPAD_DOWN
                        else -> null
                    }
                }
                TvDisplayOrientation.VERTICAL_270 -> {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> KeyEvent.KEYCODE_DPAD_LEFT
                        KeyEvent.KEYCODE_DPAD_DOWN -> KeyEvent.KEYCODE_DPAD_RIGHT
                        KeyEvent.KEYCODE_DPAD_LEFT -> KeyEvent.KEYCODE_DPAD_DOWN
                        KeyEvent.KEYCODE_DPAD_RIGHT -> KeyEvent.KEYCODE_DPAD_UP
                        else -> null
                    }
                }
                else -> null
            }

            if (remappedCode != null) {
                effectiveEvent = KeyEvent(
                    event.downTime,
                    event.eventTime,
                    event.action,
                    remappedCode,
                    event.repeatCount,
                    event.metaState,
                    event.deviceId,
                    event.scanCode,
                    event.flags,
                    event.source
                )
            }
        }

        if (effectiveEvent.action == KeyEvent.ACTION_DOWN) {
            val current = viewModel.uiState.value

            // 1. Manejo del botón ATRÁS en cualquier pantalla (primero cierra el modal orientado superior si hay uno)
            if (effectiveEvent.keyCode == KeyEvent.KEYCODE_BACK || effectiveEvent.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (modalOverlayController.dismissTop()) {
                    return true
                }
                if (current is TvUiState.RoutinesCatalog) {
                    if (current.showHistory) {
                        viewModel.closeWorkoutHistory()
                        return true
                    }
                    if (current.blockedRoutineAttempt != null) {
                        viewModel.dismissBlockedRoutineDialog()
                        return true
                    }
                    if (current.showSignOutDialog) {
                        viewModel.dismissSignOutDialog()
                        return true
                    }
                    if (current.offlineWarning != null) {
                        viewModel.dismissOfflineWarning()
                        return true
                    }
                } else if (current is TvUiState.Connected) {
                    viewModel.openRoutinesCatalog()
                    return true
                } else if (current is TvUiState.LiveWorkout) {
                    if (current.isStandalone) {
                        viewModel.exitWorkoutToCatalog()
                    } else {
                        viewModel.exitCompanionWorkoutToCatalog()
                    }
                    return true
                } else if (current is TvUiState.Summary) {
                    viewModel.openRoutinesCatalog()
                    return true
                }
            }

            // 2. Control de medios estándar (Play/Pause desde botones multimedia de mandos de TV)
            when (effectiveEvent.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (current is TvUiState.LiveWorkout) {
                        viewModel.toggleWorkoutPause()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (current is TvUiState.LiveWorkout) {
                        viewModel.nextExercise()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (current is TvUiState.LiveWorkout) {
                        viewModel.previousExercise()
                        return true
                    }
                }
            }

            // Desestimar aviso modal con OK/ENTER si está visible
            if (current is TvUiState.RoutinesCatalog && current.offlineWarning != null) {
                if (effectiveEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || effectiveEvent.keyCode == KeyEvent.KEYCODE_ENTER) {
                    viewModel.dismissOfflineWarning()
                    return true
                }
            }
        }

        // Dejar que el sistema de foco de Android TV y Compose maneje el D-Pad (UP, DOWN, LEFT, RIGHT, OK)
        return super.dispatchKeyEvent(effectiveEvent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun TvLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.FitnessCenter,
                contentDescription = null,
                tint = KynectiaLime,
                modifier = Modifier.size(60.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            CircularProgressIndicator(
                color = KynectiaLime,
                strokeWidth = 4.dp,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "INICIALIZANDO KYNECTIA TV...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = TextSecondary,
                letterSpacing = 2.sp
            )
        }
    }
}

@Composable
private fun TvErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onContinueOffline: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = KynectiaOrange,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "ERROR DE CONEXIÓN",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.6f)
            )
            Spacer(modifier = Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KynectiaLime,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reintentar Conexión", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onContinueOffline,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkSurfaceVariant,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.FitnessCenter, contentDescription = null, modifier = Modifier.size(20.dp), tint = CianTech)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Modo Sin Conexión", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
