package com.kynectia.tv

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import coil.Coil
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.tv.music.SpotifyVolumeHudState
import com.kynectia.tv.music.TvKeepAliveService
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.system.TvAutoStartManager
import com.kynectia.tv.system.TvMouseModeManager
import com.kynectia.tv.system.TvWorkoutPanelsManager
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
import com.kynectia.tv.ui.common.TvAdOverlayHost
import com.kynectia.tv.ui.common.TvCatalogInfoHost
import com.kynectia.tv.ui.common.TvRemoteExerciseHost
import com.kynectia.tv.ui.common.TvReminderAlertHost
import com.kynectia.tv.ui.common.TvModalOverlayController
import com.kynectia.tv.ui.common.TvModalOverlayHost
import com.kynectia.tv.ui.common.TvMouseCursorOverlay
import com.kynectia.tv.ui.common.TvPersistentMusicBar
import com.kynectia.tv.ui.common.TvUserDeactivatedScreen

class MainActivity : ComponentActivity() {

    private val viewModel: TvViewModel by viewModels()
    private val modalOverlayController = TvModalOverlayController()
    private var screenReceiverRegistered = false
    private var isBypassingToggleKey = false

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF,
                Intent.ACTION_DREAMING_STARTED,
                Intent.ACTION_SHUTDOWN -> TvMusicControlManager.onScreenTurnedOff(applicationContext)
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_DREAMING_STOPPED -> {
                    TvMusicControlManager.onScreenTurnedOn(applicationContext)
                    viewModel.onTvWakeOrPowerOn()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!intent.getStringExtra("auto_started_reason").isNullOrBlank()) {
            TvMusicControlManager.onWakeOrColdBoot(applicationContext)
            viewModel.onTvWakeOrPowerOn()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TvAutoStartManager.init(applicationContext)
        TvMouseModeManager.init(applicationContext)
        TvWorkoutPanelsManager.init(applicationContext)
        com.kynectia.tv.system.TvVolumeKeysManager.init(applicationContext)
        TvMouseModeManager.attachTouchDispatcher { ev ->
            super.dispatchTouchEvent(ev)
        }
        if (TvAutoStartManager.isEnabled(applicationContext) ||
            TvMusicControlManager.isAutoResumeEnabled(applicationContext)
        ) {
            TvKeepAliveService.start(applicationContext)
        }
        if (!intent?.getStringExtra("auto_started_reason").isNullOrBlank()) {
            TvMusicControlManager.onWakeOrColdBoot(applicationContext)
        }
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_SHUTDOWN)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_DREAMING_STOPPED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenWakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenWakeReceiver, filter)
            }
            screenReceiverRegistered = true
        } catch (_: Exception) {}
        setContent {
            KynectiaTvTheme {
                val uiState by viewModel.uiState.collectAsState()
                val orientationMode by viewModel.orientationMode.collectAsState()
                val isSoundEnabled by viewModel.isSoundEnabled.collectAsState()
                val isUserDeactivated by viewModel.isUserDeactivated.collectAsState()
                val density = LocalDensity.current.density
                var rootWidthPx by remember { mutableFloatStateOf(0f) }
                var rootHeightPx by remember { mutableFloatStateOf(0f) }
                var windowOffsetX by remember { mutableFloatStateOf(0f) }
                var windowOffsetY by remember { mutableFloatStateOf(0f) }

                LaunchedEffect(orientationMode, rootWidthPx, rootHeightPx, windowOffsetX, windowOffsetY, density) {
                    TvMouseModeManager.updateViewport(
                        orientation = orientationMode,
                        physicalWidth = rootWidthPx,
                        physicalHeight = rootHeightPx,
                        density = density,
                        windowOffsetX = windowOffsetX,
                        windowOffsetY = windowOffsetY
                    )
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DarkBackground)
                        .onGloballyPositioned { coords ->
                            rootWidthPx = coords.size.width.toFloat()
                            rootHeightPx = coords.size.height.toFloat()
                            val pos = coords.positionInWindow()
                            windowOffsetX = pos.x
                            windowOffsetY = pos.y
                        }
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
                        val isCristalFullScreenWorkout = TvThemeManager.selectedVisualTheme == TvVisualTheme.CRISTAL &&
                            uiState is TvUiState.LiveWorkout
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(DarkBackground)
                        ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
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
                            if (!isCristalFullScreenWorkout) {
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
                                        historyInitialDate = state.historyInitialDate,
                                        historyJumpToLatest = state.historyJumpToLatest,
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
                                        onOpenHistoryAtDate = { dateIso ->
                                            viewModel.openWorkoutHistory(initialDate = dateIso, jumpToLatestIfBlank = true)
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
                                        onNetworkModeChanged = { viewModel.onNetworkConnectionModeChanged() },
                                        onToggleMyRoutine = { routineId -> viewModel.toggleRoutineInMyRoutines(routineId) },
                                        onMoveMyRoutine = { routineId, delta -> viewModel.moveMyRoutine(routineId, delta) },
                                        onToggleCyclicRoutines = { enabled -> viewModel.setCyclicRoutinesEnabled(enabled) },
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
                        }

                        // MODALES Y PANELES ORIENTADOS (siempre encima de las pantallas y sobre la barra de música)
                        TvModalOverlayHost(controller = modalOverlayController)

                        // MODAL DE INFORMACIÓN DE GRUPO MUSCULAR / IMPLEMENTO (siempre encima de cualquier modal)
                        TvCatalogInfoHost()

                        // MODAL DE EJERCICIO SOLICITADO REMOTAMENTE (ej. Amazon Alexa)
                        TvRemoteExerciseHost()
                        }

                        // BARRA DE MÚSICA PERSISTENTE (una sola instancia viva debajo de pantallas y modales)
                        if (uiState !is TvUiState.Loading && !isCristalFullScreenWorkout) {
                            val isTallPortrait = orientationMode == TvDisplayOrientation.VERTICAL_90 ||
                                orientationMode == TvDisplayOrientation.VERTICAL_270
                            TvPersistentMusicBar(isCompact = isTallPortrait)
                        }
                        }

                        // MODAL DE PUBLICIDAD (solo para planes que muestran publicidad)
                        TvAdOverlayHost(
                            uiState = uiState,
                            isUserDeactivated = isUserDeactivated
                        )

                        // ALERTAS DE RECORDATORIOS EN TV (solo los que tienen notify_on_tv = true)
                        TvReminderAlertHost(
                            uiState = uiState,
                            isUserDeactivated = isUserDeactivated
                        )

                        // HUD FLOTANTE DE VOLUMEN SPOTIFY CONNECT (al pulsar Vol+/Vol- en el control de la TV)
                        val spotifyVolHud by TvMusicControlManager.volumeHudState.collectAsState()
                        spotifyVolHud?.let { hud ->
                            TvSpotifyVolumeHudOverlay(
                                hud = hud,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 34.dp)
                            )
                        }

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

                        // PUNTERO SUPERPUESTO DEL MODO MOUSE (siempre visible sobre pantallas, modales y avisos)
                        TvMouseCursorOverlay()
                    }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
        TvMusicControlManager.onTvUiForegroundChanged(applicationContext, true)
    }

    override fun onStop() {
        TvMouseModeManager.cancelActiveInput()
        TvMouseModeManager.cancelToggleKeyPending()
        TvWorkoutPanelsManager.cancelToggleKeyPending()
        TvMusicControlManager.onTvUiForegroundChanged(applicationContext, false)
        super.onStop()
        viewModel.onAppBackgrounded()
        // Liberar caché de imágenes en RAM al pasar a segundo plano (p. ej. al abrir Spotify TV)
        // para que Android TV no cierre el proceso de Kynectia TV por falta de memoria.
        try {
            Coil.imageLoader(applicationContext).memoryCache?.clear()
        } catch (_: Exception) {}
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            TvMouseModeManager.cancelActiveInput()
            TvMouseModeManager.cancelToggleKeyPending()
            TvWorkoutPanelsManager.cancelToggleKeyPending()
        }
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
        TvMouseModeManager.cancelActiveInput()
        TvMouseModeManager.cancelToggleKeyPending()
        TvMouseModeManager.cancelKeyCapture()
        TvWorkoutPanelsManager.cancelToggleKeyPending()
        TvWorkoutPanelsManager.cancelKeyCapture()
        TvMouseModeManager.attachTouchDispatcher(null)
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenWakeReceiver) } catch (_: Exception) {}
            screenReceiverRegistered = false
        }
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
        // 0. Captura de tecla personalizada para Modo Mouse o para Ocultar/Mostrar Paneles
        if (!isBypassingToggleKey) {
            if (TvMouseModeManager.isCapturingToggleKey.value) {
                if (TvMouseModeManager.handleCaptureKeyEvent(applicationContext, event)) {
                    return true
                }
            }
            if (TvWorkoutPanelsManager.isCapturingToggleKey.value) {
                if (TvWorkoutPanelsManager.handleCaptureKeyEvent(applicationContext, event)) {
                    return true
                }
            }
            if (com.kynectia.tv.system.TvVolumeKeysManager.capturingAction.value != null) {
                if (com.kynectia.tv.system.TvVolumeKeysManager.handleCaptureKeyEvent(applicationContext, event)) {
                    return true
                }
            }
            // Teclas rápidas asignadas para subir/bajar volumen del modo actual de reproducción
            if (com.kynectia.tv.system.TvVolumeKeysManager.handleVolumeShortcutKeyEvent(applicationContext, event)) {
                return true
            }
            val replayShort: (KeyEvent, KeyEvent) -> Unit = { downEv, upEv ->
                isBypassingToggleKey = true
                try {
                    dispatchKeyEvent(downEv)
                    dispatchKeyEvent(upEv)
                } finally {
                    isBypassingToggleKey = false
                }
            }
            // Tecla rápida asignada: mantener pulsada conmuta Modo Mouse; toque corto se reenvía normal
            if (TvMouseModeManager.handleToggleShortcutKeyEvent(applicationContext, event, replayShort)) {
                return true
            }
            // Tecla rápida asignada: durante un entrenamiento oculta/muestra paneles al instante (igual que el botón superior)
            if (TvWorkoutPanelsManager.handleToggleShortcutKeyEvent(
                    event = event,
                    isInWorkout = viewModel.uiState.value is TvUiState.LiveWorkout
                )
            ) {
                return true
            }
        }

        // Los botones físicos Vol+ / Vol- del control remoto ya no controlan el modo de reproducción;
        // solo funcionan las teclas asignadas en Configuración (TvVolumeKeysManager).
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            return true
        }

        var effectiveEvent = event
        if (com.kynectia.tv.system.TvExerciseScrollController.handleRawKeyEvent(event)) {
            return true
        }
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

            // Desestimar aviso modal con OK/ENTER si está visible (solo fuera de modo mouse)
            if (!TvMouseModeManager.isEnabled.value && current is TvUiState.RoutinesCatalog && current.offlineWarning != null) {
                if (effectiveEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || effectiveEvent.keyCode == KeyEvent.KEYCODE_ENTER) {
                    viewModel.dismissOfflineWarning()
                    return true
                }
            }
        }

        // Modo Mouse: recibe el evento ORIGINAL (sin el remapeo del focus finder), ya que el puntero
        // se mueve directamente en las coordenadas visuales rotadas de la UI (Arriba/Abajo/Izquierda/Derecha
        // coinciden siempre con lo que ve el usuario en 0°, 180°, Vertical Completa, 90° y 270°).
        if (TvMouseModeManager.handleKeyEvent(event)) {
            return true
        }

        // Dejar que el sistema de foco de Android TV y Compose maneje el D-Pad (UP, DOWN, LEFT, RIGHT, OK)
        return super.dispatchKeyEvent(effectiveEvent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun TvSpotifyVolumeHudOverlay(
    hud: SpotifyVolumeHudState,
    modifier: Modifier = Modifier
) {
    val spotifyGreen = Color(0xFF1DB954)
    Surface(
        modifier = modifier.widthIn(min = 280.dp, max = 420.dp),
        shape = RoundedCornerShape(16.dp),
        color = DarkSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.5.dp, spotifyGreen.copy(alpha = 0.85f)),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    Icon(
                        imageVector = if (hud.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = spotifyGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SpeakerGroup,
                                contentDescription = null,
                                tint = spotifyGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "VOLUMEN API SPOTIFY",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = spotifyGreen,
                                letterSpacing = 0.7.sp
                            )
                        }
                        Text(
                            text = hud.deviceName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = if (hud.isMuted) "MUTE" else "${hud.volumePercent}%",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = spotifyGreen
                )
            }
            LinearProgressIndicator(
                progress = { (hud.volumePercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = spotifyGreen,
                trackColor = spotifyGreen.copy(alpha = 0.2f)
            )
        }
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
