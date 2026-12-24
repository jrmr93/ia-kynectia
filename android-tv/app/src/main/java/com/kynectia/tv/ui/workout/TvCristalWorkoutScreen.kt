package com.kynectia.tv.ui.workout

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import coil.compose.AsyncImage
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvLiveWorkoutState
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.music.TvBluetoothAudioManager
import com.kynectia.tv.music.TvBluetoothAudioUiState
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.music.TvMusicControlTarget
import com.kynectia.tv.music.TvMusicPlaybackState
import com.kynectia.tv.system.TvWorkoutPanelsManager
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.TvDisplayOrientation
import com.kynectia.tv.ui.TvExerciseVideoPlayer
import com.kynectia.tv.ui.common.AlexaAccentCyan
import com.kynectia.tv.ui.common.LocalTvModalController
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.ui.common.TvAlexaCommandsDialog
import com.kynectia.tv.ui.common.TvBluetoothAudioDialog
import com.kynectia.tv.ui.common.TvExpandedMusicDialog
import com.kynectia.tv.ui.common.TvIsotype
import com.kynectia.tv.ui.common.TvSpotifySpeakerPickerDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CristalSpotifyGreen = Color(0xFF1DB954)

/**
 * Tema visual "Cristal" para Android TV (Horizontal 16:9 y Vertical 9:16):
 * - Video del ejercicio reproduciéndose a pantalla completa de fondo con ajuste persistente
 *   de tamaño (agrandar/achicar), posición (mover arriba/abajo/izquierda/derecha) y encuadre.
 * - Navegación D-Pad determinista en Horizontal y Vertical sin trampas de foco invisibles,
 *   con grafo explícito arriba/abajo/izquierda/derecha y alto contraste de selección.
 */
@OptIn(UnstableApi::class)
@Composable
fun TvCristalWorkoutContent(
    athleteName: String,
    state: TvLiveWorkoutState,
    orientationMode: TvDisplayOrientation,
    isSoundEnabled: Boolean,
    isStandalone: Boolean,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester,
    primaryActionFocusRequester: FocusRequester,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit,
    onLogSet: () -> Unit,
    onAddSet: () -> Unit,
    onIncreaseWeight: () -> Unit,
    onDecreaseWeight: () -> Unit,
    onIncreaseReps: () -> Unit,
    onDecreaseReps: () -> Unit,
    onIncreaseRest: () -> Unit,
    onDecreaseRest: () -> Unit,
    onSelectSet: (Int) -> Unit,
    onOpenExerciseGuide: () -> Unit,
    onOpenMusicControl: () -> Unit
) {
    val context = LocalContext.current
    val musicState by TvMusicControlManager.state.collectAsState()
    val controlTarget by TvMusicControlManager.controlTarget.collectAsState()
    val btState by TvBluetoothAudioManager.state.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()

    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showSpeakerPickerDialog by remember { mutableStateOf(false) }
    var showInternalMusicDialog by remember { mutableStateOf(false) }
    var showVideoFramingHud by remember { mutableStateOf(false) }
    var showAlexaDialog by remember { mutableStateOf(false) }
    val panelsHidden by TvWorkoutPanelsManager.isPanelsHidden.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            TvWorkoutPanelsManager.setPanelsHidden(false)
        }
    }

    val videoFramingFocusRequester = remember { FocusRequester() }
    val togglePanelsFocusRequester = remember { FocusRequester() }
    val restSkipFocusRequester = remember { FocusRequester() }

    val isVerticalLayout = orientationMode.isVerticalLayout
    val videoFraming = TvThemeManager.getCristalVideoFraming(isVerticalLayout)

    // Reloj de pared en tiempo real (HH:mm) para la barra cristal superior
    var wallClockText by remember { mutableStateOf(formatCurrentWallClock()) }
    LaunchedEffect(Unit) {
        TvBluetoothAudioManager.refreshState(context)
        while (true) {
            wallClockText = formatCurrentWallClock()
            TvMusicControlManager.refreshState(context)
            TvBluetoothAudioManager.refreshState(context)
            delay(2000)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        TvBluetoothAudioManager.refreshState(context)
        if (TvBluetoothAudioManager.hasPermissions(context)) {
            if (!TvBluetoothAudioManager.forceConnectDefault(context)) {
                showBluetoothDialog = true
            }
        }
    }

    val handleBtShortPress: () -> Unit = {
        if (!TvBluetoothAudioManager.hasPermissions(context)) {
            btPermissionLauncher.launch(TvBluetoothAudioManager.requiredPermissions())
        } else if (!TvBluetoothAudioManager.forceConnectDefault(context)) {
            showBluetoothDialog = true
        }
    }

    val handleBtLongPress: () -> Unit = {
        showBluetoothDialog = true
    }

    val allowVideo = isLocalOnly || subscription.features.allowVideoPlayback
    val resolvedVideoUrl = TvApiClient.resolveMediaUrl(state.demoVideoUrl)
    val resolvedImageUrl = TvApiClient.resolveMediaUrl(state.demoImageUrl)

    val calculatedOneRm = remember(state.weightKg, state.reps) {
        calculateOneRm(state.weightKg, state.reps)
    }

    val progressFraction = if (state.totalExercises > 0) {
        ((state.currentExerciseIndex + 1).toFloat() / state.totalExercises.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val progressPercent = (progressFraction * 100f).toInt()

    val allowSpotifyApi = isLocalOnly || subscription.features.allowSpotifyIntegration
    val isUsingSpotifyApi = allowSpotifyApi && (musicState.isSpotifyConnectActive ||
        (controlTarget == TvMusicControlTarget.SPOTIFY_API && musicState.isSpotifyApiConnected))

    val effectiveResizeMode = if (videoFraming.fillScreen) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    } else {
        AspectRatioFrameLayout.RESIZE_MODE_FIT
    }

    val modalController = LocalTvModalController.current
    val hasLocalOverlay = showVideoFramingHud || showInternalMusicDialog || showBluetoothDialog || showSpeakerPickerDialog || showAlexaDialog
    val anyOverlayOpen = hasLocalOverlay || (modalController?.hasOpenModals == true)
    var hasAnyFocusInCristal by remember { mutableStateOf(false) }
    var wasResting by remember { mutableStateOf(state.isResting) }
    var wasLocalOverlayOpen by remember { mutableStateOf(false) }

    // Al aparecer el círculo de descanso, mover el foco de inmediato al botón "Saltar".
    // Al finalizar el descanso, regresar el foco al botón principal de registro.
    LaunchedEffect(state.isResting, anyOverlayOpen, panelsHidden) {
        if (!wasResting && state.isResting && !anyOverlayOpen && !panelsHidden) {
            delay(90)
            try {
                restSkipFocusRequester.requestFocus()
            } catch (_: Exception) {
                delay(90)
                try { restSkipFocusRequester.requestFocus() } catch (_: Exception) {}
            }
        } else if (wasResting && !state.isResting && !anyOverlayOpen && !panelsHidden) {
            delay(80)
            try { primaryActionFocusRequester.requestFocus() } catch (_: Exception) {}
        }
        wasResting = state.isResting
    }

    // Recuperación al cerrar cualquier diálogo interno de Cristal (Alexa, Música, BT, Parlantes, Zoom)
    LaunchedEffect(hasLocalOverlay) {
        if (hasLocalOverlay) {
            wasLocalOverlayOpen = true
        } else if (wasLocalOverlayOpen) {
            wasLocalOverlayOpen = false
            delay(110)
            if (!hasAnyFocusInCristal && modalController?.hasOpenModals != true) {
                try {
                    if (panelsHidden) {
                        togglePanelsFocusRequester.requestFocus()
                    } else if (state.isResting) {
                        restSkipFocusRequester.requestFocus()
                    } else {
                        primaryActionFocusRequester.requestFocus()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    // Watchdog anti-pérdida de foco: garantiza que Cristal NUNCA quede sin botón enfocado
    LaunchedEffect(hasAnyFocusInCristal, anyOverlayOpen, panelsHidden, state.exerciseName, state.isResting, orientationMode) {
        if (!hasAnyFocusInCristal && !anyOverlayOpen) {
            delay(170)
            if (!hasAnyFocusInCristal && !anyOverlayOpen) {
                try {
                    if (panelsHidden) {
                        togglePanelsFocusRequester.requestFocus()
                    } else if (state.isResting) {
                        restSkipFocusRequester.requestFocus()
                    } else {
                        primaryActionFocusRequester.requestFocus()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    // Al ocultar paneles, asegurar que el foco D-Pad quede inmediatamente en el botón de mostrar
    LaunchedEffect(panelsHidden) {
        if (panelsHidden) {
            showVideoFramingHud = false
            delay(70)
            try { togglePanelsFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CristalBgDeep)
            .clipToBounds()
    ) {
        // ============================================================
        // CAPA 0: VIDEO DEL EJERCICIO DE FONDO (CON ZOOM Y POSICIÓN)
        // ============================================================
        if (!resolvedVideoUrl.isNullOrBlank() && allowVideo) {
            TvExerciseVideoPlayer(
                videoUrl = resolvedVideoUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                resizeMode = effectiveResizeMode,
                videoScale = videoFraming.scale,
                videoOffsetXFraction = videoFraming.offsetX,
                videoOffsetYFraction = videoFraming.offsetY
            )
        } else if (!resolvedImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = resolvedImageUrl,
                contentDescription = state.exerciseName,
                contentScale = if (videoFraming.fillScreen) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = videoFraming.scale
                        scaleY = videoFraming.scale
                        translationX = size.width * videoFraming.offsetX
                        translationY = size.height * videoFraming.offsetY
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF162736), CristalBgDeep)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = CristalCyan.copy(alpha = 0.22f),
                    modifier = Modifier.size(110.dp)
                )
            }
        }

        // Velos sutiles superior e inferior (no bloquean ni roban foco D-Pad)
        if (!panelsHidden) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isVerticalLayout) 210.dp else 155.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xB3070C12), Color(0x4D070C12), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isVerticalLayout) 390.dp else 245.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x66070C12), Color(0xCC060B10))
                        )
                    )
            )
        }

        // ============================================================
        // CAPA 1: INTERFAZ CRISTAL CON FOCO D-PAD DETERMINISTA
        // ============================================================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { hasAnyFocusInCristal = it.hasFocus }
                .focusProperties {
                    canFocus = !hasLocalOverlay
                    onEnter = {
                        if (hasLocalOverlay) cancelFocusChange()
                    }
                }
        ) {
            if (isVerticalLayout) {
                TvCristalVerticalOverlay(
                    athleteName = athleteName,
                    state = state,
                    wallClockText = wallClockText,
                    isLocalOnly = isLocalOnly,
                    isSoundEnabled = isSoundEnabled,
                    calculatedOneRm = calculatedOneRm,
                    progressFraction = progressFraction,
                    progressPercent = progressPercent,
                    musicState = musicState,
                    btState = btState,
                    isUsingSpotifyApi = isUsingSpotifyApi,
                    videoFramingActive = !videoFraming.isDefault,
                    panelsHidden = panelsHidden,
                    togglePanelsFocusRequester = togglePanelsFocusRequester,
                    onTogglePanelsHidden = { TvWorkoutPanelsManager.togglePanelsHidden(showFeedback = false) },
                    onRotateScreen = onRotateScreen,
                    rotateFocusRequester = rotateFocusRequester,
                    primaryActionFocusRequester = primaryActionFocusRequester,
                    restSkipFocusRequester = restSkipFocusRequester,
                    videoFramingFocusRequester = videoFramingFocusRequester,
                    onToggleSound = onToggleSound,
                    onTogglePause = onTogglePause,
                    onSkipRest = onSkipRest,
                    onNextExercise = onNextExercise,
                    onPrevExercise = onPrevExercise,
                    onDisconnect = onDisconnect,
                    onFinishWorkout = onFinishWorkout,
                    onLogSet = onLogSet,
                    onAddSet = onAddSet,
                    onIncreaseWeight = onIncreaseWeight,
                    onDecreaseWeight = onDecreaseWeight,
                    onIncreaseReps = onIncreaseReps,
                    onDecreaseReps = onDecreaseReps,
                    onIncreaseRest = onIncreaseRest,
                    onDecreaseRest = onDecreaseRest,
                    onSelectSet = onSelectSet,
                    onOpenExerciseGuide = onOpenExerciseGuide,
                    onOpenMusicApps = { showInternalMusicDialog = true },
                    onOpenSpeakers = { showSpeakerPickerDialog = true },
                    onOpenVideoFraming = { showVideoFramingHud = true },
                    onOpenAlexaCommands = { showAlexaDialog = true },
                    onBtShortPress = handleBtShortPress,
                    onBtLongPress = handleBtLongPress
                )
            } else {
                TvCristalHorizontalOverlay(
                    athleteName = athleteName,
                    state = state,
                    wallClockText = wallClockText,
                    isLocalOnly = isLocalOnly,
                    isSoundEnabled = isSoundEnabled,
                    calculatedOneRm = calculatedOneRm,
                    progressFraction = progressFraction,
                    progressPercent = progressPercent,
                    musicState = musicState,
                    btState = btState,
                    isUsingSpotifyApi = isUsingSpotifyApi,
                    videoFramingActive = !videoFraming.isDefault,
                    panelsHidden = panelsHidden,
                    togglePanelsFocusRequester = togglePanelsFocusRequester,
                    onTogglePanelsHidden = { TvWorkoutPanelsManager.togglePanelsHidden(showFeedback = false) },
                    onRotateScreen = onRotateScreen,
                    rotateFocusRequester = rotateFocusRequester,
                    primaryActionFocusRequester = primaryActionFocusRequester,
                    restSkipFocusRequester = restSkipFocusRequester,
                    videoFramingFocusRequester = videoFramingFocusRequester,
                    onToggleSound = onToggleSound,
                    onTogglePause = onTogglePause,
                    onSkipRest = onSkipRest,
                    onNextExercise = onNextExercise,
                    onPrevExercise = onPrevExercise,
                    onDisconnect = onDisconnect,
                    onFinishWorkout = onFinishWorkout,
                    onLogSet = onLogSet,
                    onAddSet = onAddSet,
                    onIncreaseWeight = onIncreaseWeight,
                    onDecreaseWeight = onDecreaseWeight,
                    onIncreaseReps = onIncreaseReps,
                    onDecreaseReps = onDecreaseReps,
                    onIncreaseRest = onIncreaseRest,
                    onDecreaseRest = onDecreaseRest,
                    onSelectSet = onSelectSet,
                    onOpenExerciseGuide = onOpenExerciseGuide,
                    onOpenMusicApps = { showInternalMusicDialog = true },
                    onOpenSpeakers = { showSpeakerPickerDialog = true },
                    onOpenVideoFraming = { showVideoFramingHud = true },
                    onOpenAlexaCommands = { showAlexaDialog = true },
                    onBtShortPress = handleBtShortPress,
                    onBtLongPress = handleBtLongPress
                )
            }
        }

        // ============================================================
        // CAPA 2: PANEL FLOTANTE EN VIVO PARA AGRANDAR/ACHICAR/MOVER VIDEO
        // ============================================================
        if (showVideoFramingHud) {
            val scope = rememberCoroutineScope()
            CristalLiveVideoFramingHud(
                isVertical = isVerticalLayout,
                framing = videoFraming,
                onDismiss = {
                    showVideoFramingHud = false
                    scope.launch {
                        delay(80)
                        try { videoFramingFocusRequester.requestFocus() } catch (_: Exception) {}
                    }
                },
                modifier = Modifier
                    .align(if (isVerticalLayout) Alignment.BottomCenter else Alignment.CenterEnd)
                    .padding(16.dp)
            )
        }

        // Diálogos musicales / Bluetooth / Parlantes Spotify integrados en Cristal
        if (showInternalMusicDialog) {
            TvExpandedMusicDialog(
                onDismiss = { showInternalMusicDialog = false },
                onOpenBluetooth = {
                    showInternalMusicDialog = false
                    showBluetoothDialog = true
                },
                onOpenSpotifySpeakers = {
                    showInternalMusicDialog = false
                    showSpeakerPickerDialog = true
                }
            )
        }
        if (showBluetoothDialog) {
            TvBluetoothAudioDialog(onDismiss = { showBluetoothDialog = false })
        }
        if (showSpeakerPickerDialog) {
            TvSpotifySpeakerPickerDialog(onDismiss = { showSpeakerPickerDialog = false })
        }
        if (showAlexaDialog) {
            TvAlexaCommandsDialog(onDismiss = { showAlexaDialog = false })
        }
    }
}

// ============================================================================
// DISEÑO CRISTAL HORIZONTAL (16:9 - Navegación D-Pad determinista por zonas)
// ============================================================================
@Composable
private fun TvCristalHorizontalOverlay(
    athleteName: String,
    state: TvLiveWorkoutState,
    wallClockText: String,
    isLocalOnly: Boolean,
    isSoundEnabled: Boolean,
    calculatedOneRm: Int,
    progressFraction: Float,
    progressPercent: Int,
    musicState: TvMusicPlaybackState,
    btState: TvBluetoothAudioUiState,
    isUsingSpotifyApi: Boolean,
    videoFramingActive: Boolean,
    panelsHidden: Boolean,
    togglePanelsFocusRequester: FocusRequester,
    onTogglePanelsHidden: () -> Unit,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester,
    primaryActionFocusRequester: FocusRequester,
    restSkipFocusRequester: FocusRequester,
    videoFramingFocusRequester: FocusRequester,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit,
    onLogSet: () -> Unit,
    onAddSet: () -> Unit,
    onIncreaseWeight: () -> Unit,
    onDecreaseWeight: () -> Unit,
    onIncreaseReps: () -> Unit,
    onDecreaseReps: () -> Unit,
    onIncreaseRest: () -> Unit,
    onDecreaseRest: () -> Unit,
    onSelectSet: (Int) -> Unit,
    onOpenExerciseGuide: () -> Unit,
    onOpenMusicApps: () -> Unit,
    onOpenSpeakers: () -> Unit,
    onOpenVideoFraming: () -> Unit,
    onOpenAlexaCommands: () -> Unit,
    onBtShortPress: () -> Unit,
    onBtLongPress: () -> Unit
) {
    val context = LocalContext.current
    val pulseAlpha = rememberCristalPulseAlpha()

    // Anclas de foco deterministas entre todas las zonas del modo Horizontal
    val topBtFocus = remember { FocusRequester() }
    val topAlexaFocus = remember { FocusRequester() }
    val guideFocus = remember { FocusRequester() }
    val activeSetFocus = remember { FocusRequester() }
    val restSkipFocus = restSkipFocusRequester
    val restMinusFocus = remember { FocusRequester() }
    val restPlusFocus = remember { FocusRequester() }

    val musicArtFocus = remember { FocusRequester() }
    val musicPrevFocus = remember { FocusRequester() }
    val musicPlayFocus = remember { FocusRequester() }
    val musicNextFocus = remember { FocusRequester() }
    val musicSpeakerFocus = remember { FocusRequester() }
    val musicAppsFocus = remember { FocusRequester() }

    val repsMinusFocus = remember { FocusRequester() }
    val repsPlusFocus = remember { FocusRequester() }
    val weightMinusFocus = remember { FocusRequester() }
    val weightPlusFocus = remember { FocusRequester() }
    val restStepMinusFocus = remember { FocusRequester() }
    val restStepPlusFocus = remember { FocusRequester() }

    val pauseFocus = remember { FocusRequester() }
    val addSetFocus = remember { FocusRequester() }
    val prevExFocus = remember { FocusRequester() }
    val nextExFocus = remember { FocusRequester() }

    val finishFocus = remember { FocusRequester() }
    val audioFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }

    val upperFromDock = if (state.isResting) restSkipFocus else activeSetFocus

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. FILA SUPERIOR: 3 PÍLDORAS FLOTANTES DE CRISTAL
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // 1A. Izquierda: Logo K + KYNECTIA | Rutina + Atleta + Ejercicio
            CristalGlassCard(
                cornerRadius = 20.dp,
                backgroundColor = CristalGlassSurface,
                modifier = Modifier.widthIn(min = 250.dp, max = 330.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0x3316D6DF))
                                .border(1.dp, CristalCyan.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            TvIsotype(size = 22.dp)
                        }
                        Text(
                            text = "KYNECTIA",
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            letterSpacing = 1.6.sp,
                            color = CristalCyan,
                            maxLines = 1
                        )
                        if (!panelsHidden) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(24.dp)
                                    .background(CristalGlassBorderSoft)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.routineName.ifBlank { "ENTRENAMIENTO" }.uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CristalTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Atleta: $athleteName",
                                    fontSize = 10.sp,
                                    color = CristalTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        CristalTinyIconButton(
                            icon = if (panelsHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (panelsHidden) "Mostrar paneles" else "Ocultar paneles",
                            tint = if (panelsHidden) CristalCyan else CristalTextPrimary,
                            onClick = onTogglePanelsHidden,
                            modifier = Modifier
                                .focusRequester(togglePanelsFocusRequester)
                                .cristalDirFocus(
                                    up = FocusRequester.Cancel,
                                    down = if (panelsHidden) FocusRequester.Cancel else guideFocus,
                                    left = FocusRequester.Cancel,
                                    right = if (panelsHidden) FocusRequester.Cancel else topBtFocus
                                )
                        )
                    }

                    if (!panelsHidden) {
                    HorizontalDivider(color = CristalGlassBorderSoft, thickness = 0.8.dp)

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${state.totalExercises.coerceAtLeast(1)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            color = CristalTextSecondary
                        )
                        Text(
                            text = state.exerciseName.ifBlank { "Preparando ejercicio..." },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = CristalTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.sp
                        )
                        TvExerciseEnglishSubtitle(
                            exerciseName = state.exerciseName,
                            exerciseNameEn = state.exerciseNameEn,
                            glassStyle = true,
                            compact = true
                        )
                        TvEquipmentBadge(
                            exerciseName = state.exerciseName,
                            equipmentNames = state.equipmentNames,
                            glassStyle = true,
                            compact = true,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    }
                }
            }

            if (!panelsHidden) {
            // 1B. Centro: EN VIVO + Anillo Progreso + Ejercicio + Sub-píldora
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CristalGlassCard(
                    cornerRadius = 999.dp,
                    backgroundColor = CristalGlassSurface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (state.isPaused) Color(0x33F59E0B) else Color(0x2E00F28B),
                            border = BorderStroke(
                                1.dp,
                                if (state.isPaused) WarningAmber.copy(alpha = 0.7f) else CristalEmerald.copy(alpha = 0.65f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (state.isPaused) WarningAmber else CristalEmerald.copy(alpha = pulseAlpha))
                                )
                                Text(
                                    text = if (state.isPaused) "EN PAUSA" else "EN VIVO",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (state.isPaused) WarningAmber else CristalEmerald,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }

                        CristalMiniProgressRing(
                            progress = progressFraction,
                            percent = progressPercent,
                            size = 34.dp
                        )

                        Column {
                            Text(
                                text = "EJERCICIO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CristalTextSecondary,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = "${state.currentExerciseIndex + 1} / ${state.totalExercises.coerceAtLeast(1)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                color = CristalTextPrimary
                            )
                        }
                    }
                }

                CristalGlassCard(
                    cornerRadius = 999.dp,
                    backgroundColor = CristalGlassPill
                ) {
                    val mins = state.elapsedWorkoutSeconds / 60
                    val secs = state.elapsedWorkoutSeconds % 60
                    val elapsedFormatted = String.format(Locale.US, "%02d:%02d", mins, secs)
                    val metaText = buildString {
                        append("SERIES: ${state.totalSets}")
                        if (calculatedOneRm > 0) append("  •  1RM ESTIMADO: $calculatedOneRm kg")
                        append("  •  $elapsedFormatted")
                    }
                    Text(
                        text = metaText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = CristalTextPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            // 1C. Derecha: Reloj + WiFi + BT (foco enlazado) + Audio
            CristalGlassCard(
                cornerRadius = 999.dp,
                backgroundColor = CristalGlassSurface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = CristalTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = wallClockText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = CristalTextPrimary
                    )
                    Icon(
                        imageVector = if (isLocalOnly) Icons.Default.WifiOff else Icons.Default.Wifi,
                        contentDescription = null,
                        tint = if (isLocalOnly) WarningAmber else CristalTextPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                    CristalBluetoothIconButton(
                        isConnected = btState.connectedDeviceName != null,
                        isConnecting = btState.isConnecting,
                        onClick = onBtShortPress,
                        onLongClick = onBtLongPress,
                        modifier = Modifier
                            .focusRequester(topBtFocus)
                            .cristalDirFocus(
                                up = FocusRequester.Cancel,
                                down = if (state.isResting) restSkipFocus else activeSetFocus,
                                left = togglePanelsFocusRequester,
                                right = topAlexaFocus
                            )
                    )
                    CristalTinyIconButton(
                        icon = Icons.Default.RecordVoiceOver,
                        contentDescription = "Comandos de voz Alexa",
                        tint = AlexaAccentCyan,
                        onClick = onOpenAlexaCommands,
                        modifier = Modifier
                            .focusRequester(topAlexaFocus)
                            .cristalDirFocus(
                                up = FocusRequester.Cancel,
                                down = if (state.isResting) restSkipFocus else activeSetFocus,
                                left = topBtFocus,
                                right = FocusRequester.Cancel
                            )
                    )
                    Icon(
                        imageVector = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "Audio",
                        tint = if (isSoundEnabled) CristalTextPrimary else CristalTextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            } // fin if (!panelsHidden) 1B + 1C
        }

        if (!panelsHidden) {
        // 2. ZONA CENTRAL DEL VIDEO (o ANILLO DE DESCANSO FLOTANTE)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            if (state.isResting) {
                CristalFloatingRestOverlay(
                    restRemaining = state.restSecondsRemaining,
                    restTotal = state.restSecondsTotal,
                    nextSet = state.currentSetNumber,
                    totalSets = state.totalSets,
                    compact = false,
                    minusFocus = restMinusFocus,
                    plusFocus = restPlusFocus,
                    skipFocus = restSkipFocus,
                    upFocus = topBtFocus,
                    downFocus = activeSetFocus,
                    onDecreaseRest = onDecreaseRest,
                    onIncreaseRest = onIncreaseRest,
                    onSkipRest = onSkipRest
                )
            }
        }

        // 3. ZONA INFERIOR: FILA GUÍA + SERIES + CONSOLA CRISTAL UNIFICADA
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 3A. Fila flotante: Guía (izquierda) <-> Series seleccionables (derecha)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                var guideFocused by remember { mutableStateOf(false) }
                val guideScale by animateFloatAsState(if (guideFocused) 1.05f else 1f, label = "guideScale")
                Surface(
                    onClick = onOpenExerciseGuide,
                    shape = RoundedCornerShape(999.dp),
                    color = if (guideFocused) CristalCyan else CristalGlassPill,
                    border = BorderStroke(
                        width = if (guideFocused) 2.5.dp else 1.dp,
                        color = if (guideFocused) Color.White else CristalGlassBorder
                    ),
                    modifier = Modifier
                        .scale(guideScale)
                        .focusRequester(guideFocus)
                        .cristalDirFocus(
                            up = if (state.isResting) restMinusFocus else togglePanelsFocusRequester,
                            down = musicArtFocus,
                            left = FocusRequester.Cancel,
                            right = activeSetFocus
                        )
                        .onFocusChanged { guideFocused = it.isFocused }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (guideFocused) CristalOnEmerald else CristalCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (guideFocused) "OK • Abrir instrucciones y tips"
                                   else "Guía: Instrucciones y tips • Cadencia 3-1-1-0",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (guideFocused) CristalOnEmerald else CristalTextPrimary,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                CristalSetPillsRow(
                    totalSets = state.totalSets,
                    currentSet = state.currentSetNumber,
                    completedSetsCount = state.completedSetsCount,
                    completedSetNumbers = state.completedSetNumbers,
                    weightKg = state.weightKg,
                    reps = state.reps,
                    activeSetFocus = activeSetFocus,
                    upFocus = if (state.isResting) restSkipFocus else topBtFocus,
                    downFocus = primaryActionFocusRequester,
                    leftEdgeFocus = guideFocus,
                    onSelectSet = onSelectSet,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            // 3B. CONSOLA INFERIOR DE CRISTAL
            CristalGlassCard(
                cornerRadius = 24.dp,
                backgroundColor = CristalGlassSurfaceStrong,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // IZQUIERDA: Reproductor de música cristal + SERIE ACTUAL
                    Column(
                        modifier = Modifier.weight(1.22f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CristalEmbeddedMusicWidget(
                            musicState = musicState,
                            btState = btState,
                            isUsingSpotifyApi = isUsingSpotifyApi,
                            compact = false,
                            artFocus = musicArtFocus,
                            prevFocus = musicPrevFocus,
                            playFocus = musicPlayFocus,
                            nextFocus = musicNextFocus,
                            speakerFocus = musicSpeakerFocus,
                            appsFocus = musicAppsFocus,
                            upFocus = guideFocus,
                            rightExitFocus = repsMinusFocus,
                            onOpenApp = {
                                if (!TvMusicControlManager.openActiveMusicAppWithoutClosing(context)) {
                                    onOpenMusicApps()
                                }
                            },
                            onPrev = { TvMusicControlManager.skipPrevious(context) },
                            onPlayPause = { TvMusicControlManager.togglePlayPause(context) },
                            onNext = { TvMusicControlManager.skipNext(context) },
                            onOpenSpeakers = onOpenSpeakers,
                            onOpenApps = onOpenMusicApps
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "SERIE ACTUAL:",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CristalTextSecondary,
                                    letterSpacing = 0.6.sp
                                )
                                Text(
                                    text = "${state.currentSetNumber} / ${state.totalSets.coerceAtLeast(1)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    color = CristalTextPrimary
                                )
                            }
                            CristalSetStepNodes(
                                totalSets = state.totalSets,
                                currentSet = state.currentSetNumber,
                                completedSetsCount = state.completedSetsCount,
                                completedSetNumbers = state.completedSetNumbers
                            )
                        }
                    }

                    // CENTRO: 3 Tarjetas Stepper enlazadas Izq <-> Der y Arriba -> Series
                    Row(
                        modifier = Modifier.weight(1.70f),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        CristalMetricStepperCard(
                            label = "REPS",
                            valueText = "${state.reps}",
                            subtitle = "±1 rep",
                            minusFocus = repsMinusFocus,
                            plusFocus = repsPlusFocus,
                            leftOfMinus = musicAppsFocus,
                            rightOfPlus = weightMinusFocus,
                            upTarget = upperFromDock,
                            downTarget = finishFocus,
                            onDecrease = onDecreaseReps,
                            onIncrease = onIncreaseReps,
                            modifier = Modifier
                                .weight(0.95f)
                                .height(94.dp)
                        )
                        CristalMetricStepperCard(
                            label = "CARGA (KG)",
                            valueText = String.format(Locale.US, "%.1f", state.weightKg),
                            subtitle = "±2.5 kg",
                            minusFocus = weightMinusFocus,
                            plusFocus = weightPlusFocus,
                            leftOfMinus = repsPlusFocus,
                            rightOfPlus = restStepMinusFocus,
                            upTarget = upperFromDock,
                            downTarget = audioFocus,
                            onDecrease = onDecreaseWeight,
                            onIncrease = onIncreaseWeight,
                            modifier = Modifier
                                .weight(1.08f)
                                .height(94.dp)
                        )
                        CristalMetricStepperCard(
                            label = "DESCANSO",
                            valueText = formatCristalRest(if (state.isResting) state.restSecondsRemaining else state.restSecondsTotal),
                            subtitle = "±15 s",
                            highlightValue = state.isResting,
                            minusFocus = restStepMinusFocus,
                            plusFocus = restStepPlusFocus,
                            leftOfMinus = weightPlusFocus,
                            rightOfPlus = primaryActionFocusRequester,
                            upTarget = upperFromDock,
                            downTarget = rotateFocusRequester,
                            onDecrease = onDecreaseRest,
                            onIncrease = onIncreaseRest,
                            modifier = Modifier
                                .weight(1.12f)
                                .height(94.dp)
                        )
                    }

                    // DERECHA: CTA Esmeralda + 2 filas de controles cristalinos (incluyendo botón Zoom)
                    Column(
                        modifier = Modifier.weight(1.38f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CristalPrimaryEmeraldButton(
                            label = if (state.isResting) "SALTAR DESCANSO" else "REGISTRAR SERIE",
                            icon = if (state.isResting) Icons.Default.SkipNext else Icons.Default.Check,
                            onClick = if (state.isResting) onSkipRest else onLogSet,
                            focusRequester = primaryActionFocusRequester,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .cristalDirFocus(
                                    up = upperFromDock,
                                    down = pauseFocus,
                                    left = restStepPlusFocus,
                                    right = FocusRequester.Cancel
                                )
                        )

                        // Fila 1: Pausar | + Serie | Ant. | Sig.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CristalGlassActionButton(
                                icon = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                label = if (state.isPaused) "Seguir" else "Pausar",
                                accentTint = if (state.isPaused) WarningAmber else CristalTextPrimary,
                                onClick = onTogglePause,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(pauseFocus)
                                    .cristalDirFocus(
                                        up = primaryActionFocusRequester,
                                        down = finishFocus,
                                        left = restStepPlusFocus,
                                        right = addSetFocus
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.Add,
                                label = "Serie",
                                onClick = onAddSet,
                                modifier = Modifier
                                    .weight(0.95f)
                                    .focusRequester(addSetFocus)
                                    .cristalDirFocus(
                                        up = primaryActionFocusRequester,
                                        down = audioFocus,
                                        left = pauseFocus,
                                        right = prevExFocus
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.SkipPrevious,
                                label = "Ant.",
                                onClick = onPrevExercise,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .focusRequester(prevExFocus)
                                    .cristalDirFocus(
                                        up = primaryActionFocusRequester,
                                        down = rotateFocusRequester,
                                        left = addSetFocus,
                                        right = nextExFocus
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.SkipNext,
                                label = "Sig.",
                                onClick = onNextExercise,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .focusRequester(nextExFocus)
                                    .cristalDirFocus(
                                        up = primaryActionFocusRequester,
                                        down = exitFocus,
                                        left = prevExFocus,
                                        right = FocusRequester.Cancel
                                    )
                            )
                        }

                        // Fila 2: Fin | Audio | Girar | Zoom | Salir
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CristalGlassActionButton(
                                icon = Icons.Default.Flag,
                                label = "Fin",
                                accentTint = CristalEmerald,
                                onClick = onFinishWorkout,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .focusRequester(finishFocus)
                                    .cristalDirFocus(
                                        up = pauseFocus,
                                        down = FocusRequester.Cancel,
                                        left = restStepPlusFocus,
                                        right = audioFocus
                                    )
                            )
                            CristalGlassActionButton(
                                icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                label = "Audio",
                                accentTint = if (isSoundEnabled) CristalTextPrimary else CristalTextMuted,
                                onClick = onToggleSound,
                                modifier = Modifier
                                    .weight(1.0f)
                                    .focusRequester(audioFocus)
                                    .cristalDirFocus(
                                        up = addSetFocus,
                                        down = FocusRequester.Cancel,
                                        left = finishFocus,
                                        right = rotateFocusRequester
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.ScreenRotation,
                                label = "Girar",
                                accentTint = CristalCyan,
                                onClick = onRotateScreen,
                                modifier = Modifier
                                    .weight(0.95f)
                                    .focusRequester(rotateFocusRequester)
                                    .cristalDirFocus(
                                        up = prevExFocus,
                                        down = FocusRequester.Cancel,
                                        left = audioFocus,
                                        right = videoFramingFocusRequester
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.CropFree,
                                label = "Zoom",
                                accentTint = if (videoFramingActive) CristalEmerald else CristalCyan,
                                onClick = onOpenVideoFraming,
                                modifier = Modifier
                                    .weight(0.98f)
                                    .focusRequester(videoFramingFocusRequester)
                                    .cristalDirFocus(
                                        up = nextExFocus,
                                        down = FocusRequester.Cancel,
                                        left = rotateFocusRequester,
                                        right = exitFocus
                                    )
                            )
                            CristalGlassActionButton(
                                icon = Icons.Default.Close,
                                label = "Salir",
                                accentTint = ErrorRed.copy(alpha = 0.9f),
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .focusRequester(exitFocus)
                                    .cristalDirFocus(
                                        up = nextExFocus,
                                        down = FocusRequester.Cancel,
                                        left = videoFramingFocusRequester,
                                        right = FocusRequester.Cancel
                                    )
                            )
                        }
                    }
                }
            }
        }
        } // fin if (!panelsHidden) zona central + consola inferior
    }
}

// ============================================================================
// DISEÑO CRISTAL VERTICAL (9:16 - Escalera de foco D-Pad fila por fila)
// ============================================================================
@Composable
private fun TvCristalVerticalOverlay(
    athleteName: String,
    state: TvLiveWorkoutState,
    wallClockText: String,
    isLocalOnly: Boolean,
    isSoundEnabled: Boolean,
    calculatedOneRm: Int,
    progressFraction: Float,
    progressPercent: Int,
    musicState: TvMusicPlaybackState,
    btState: TvBluetoothAudioUiState,
    isUsingSpotifyApi: Boolean,
    videoFramingActive: Boolean,
    panelsHidden: Boolean,
    togglePanelsFocusRequester: FocusRequester,
    onTogglePanelsHidden: () -> Unit,
    onRotateScreen: () -> Unit,
    rotateFocusRequester: FocusRequester,
    primaryActionFocusRequester: FocusRequester,
    restSkipFocusRequester: FocusRequester,
    videoFramingFocusRequester: FocusRequester,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onPrevExercise: () -> Unit,
    onDisconnect: () -> Unit,
    onFinishWorkout: () -> Unit,
    onLogSet: () -> Unit,
    onAddSet: () -> Unit,
    onIncreaseWeight: () -> Unit,
    onDecreaseWeight: () -> Unit,
    onIncreaseReps: () -> Unit,
    onDecreaseReps: () -> Unit,
    onIncreaseRest: () -> Unit,
    onDecreaseRest: () -> Unit,
    onSelectSet: (Int) -> Unit,
    onOpenExerciseGuide: () -> Unit,
    onOpenMusicApps: () -> Unit,
    onOpenSpeakers: () -> Unit,
    onOpenVideoFraming: () -> Unit,
    onOpenAlexaCommands: () -> Unit,
    onBtShortPress: () -> Unit,
    onBtLongPress: () -> Unit
) {
    val context = LocalContext.current
    val pulseAlpha = rememberCristalPulseAlpha()

    // Escalera determinista de foco Vertical (Fila 0 .. Fila 7)
    val topBtFocus = remember { FocusRequester() }
    val topAlexaFocus = remember { FocusRequester() }
    val titleCardFocus = remember { FocusRequester() }
    val restMinusFocus = remember { FocusRequester() }
    val restPlusFocus = remember { FocusRequester() }
    val restSkipFocus = restSkipFocusRequester
    val activeSetFocus = remember { FocusRequester() }

    val repsMinusFocus = remember { FocusRequester() }
    val repsPlusFocus = remember { FocusRequester() }
    val weightMinusFocus = remember { FocusRequester() }
    val weightPlusFocus = remember { FocusRequester() }
    val restStepMinusFocus = remember { FocusRequester() }
    val restStepPlusFocus = remember { FocusRequester() }

    val pauseFocus = remember { FocusRequester() }
    val addSetFocus = remember { FocusRequester() }
    val prevExFocus = remember { FocusRequester() }
    val nextExFocus = remember { FocusRequester() }
    val finishFocus = remember { FocusRequester() }

    val musicArtFocus = remember { FocusRequester() }
    val musicPrevFocus = remember { FocusRequester() }
    val musicPlayFocus = remember { FocusRequester() }
    val musicNextFocus = remember { FocusRequester() }
    val musicSpeakerFocus = remember { FocusRequester() }
    val musicAppsFocus = remember { FocusRequester() }
    val audioFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isShortPreview = maxHeight < 650.dp
        val outerPad = if (isShortPreview) 7.dp else 12.dp
        val consoleSpacing = if (isShortPreview) 4.dp else 9.dp
        val ctaHeight = if (isShortPreview) 34.dp else 44.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = outerPad, vertical = outerPad),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. ZONA SUPERIOR VERTICAL
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isShortPreview) 5.dp else 8.dp)
            ) {
                // 1A. Barra superior de cristal
                CristalGlassCard(
                    cornerRadius = 18.dp,
                    backgroundColor = CristalGlassSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = if (isShortPreview) 6.dp else 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            TvIsotype(size = if (isShortPreview) 24.dp else 28.dp)
                            Column {
                                Text(
                                    text = "KYNECTIA",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.6.sp,
                                    color = CristalTextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = state.routineName.ifBlank { "SALA VERTICAL" }.uppercase(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                    color = CristalTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Atleta: $athleteName",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CristalTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CristalTinyIconButton(
                                icon = if (panelsHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (panelsHidden) "Mostrar paneles" else "Ocultar paneles",
                                tint = if (panelsHidden) CristalCyan else CristalTextPrimary,
                                onClick = onTogglePanelsHidden,
                                modifier = Modifier
                                    .focusRequester(togglePanelsFocusRequester)
                                    .cristalDirFocus(
                                        up = FocusRequester.Cancel,
                                        left = FocusRequester.Cancel,
                                        down = if (panelsHidden) FocusRequester.Cancel else titleCardFocus,
                                        right = if (panelsHidden) FocusRequester.Cancel else topBtFocus
                                    )
                            )
                            if (!panelsHidden) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (state.isPaused) Color(0x33F59E0B) else Color(0x2E00F28B),
                                border = BorderStroke(
                                    1.dp,
                                    if (state.isPaused) WarningAmber.copy(alpha = 0.7f) else CristalEmerald.copy(alpha = 0.65f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (state.isPaused) WarningAmber else CristalEmerald.copy(alpha = pulseAlpha))
                                    )
                                    Text(
                                        text = if (state.isPaused) "PAUSA" else "EN VIVO",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (state.isPaused) WarningAmber else CristalEmerald
                                    )
                                }
                            }

                            Text(
                                text = wallClockText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = CristalTextPrimary
                            )

                            Icon(
                                imageVector = if (isLocalOnly) Icons.Default.WifiOff else Icons.Default.Wifi,
                                contentDescription = null,
                                tint = if (isLocalOnly) WarningAmber else CristalTextPrimary.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp)
                            )

                            CristalBluetoothIconButton(
                                isConnected = btState.connectedDeviceName != null,
                                isConnecting = btState.isConnecting,
                                onClick = onBtShortPress,
                                onLongClick = onBtLongPress,
                                modifier = Modifier
                                    .focusRequester(topBtFocus)
                                    .cristalDirFocus(
                                        up = FocusRequester.Cancel,
                                        left = togglePanelsFocusRequester,
                                        down = titleCardFocus,
                                        right = topAlexaFocus
                                    )
                            )
                            CristalTinyIconButton(
                                icon = Icons.Default.RecordVoiceOver,
                                contentDescription = "Comandos de voz Alexa",
                                tint = AlexaAccentCyan,
                                onClick = onOpenAlexaCommands,
                                modifier = Modifier
                                    .focusRequester(topAlexaFocus)
                                    .cristalDirFocus(
                                        up = FocusRequester.Cancel,
                                        down = titleCardFocus,
                                        left = topBtFocus,
                                        right = FocusRequester.Cancel
                                    )
                            )
                            } // fin if (!panelsHidden) iconos derecha barra superior
                        }
                    }
                }

                // 1B. Tarjeta flotante del ejercicio actual (clickeable para ver instrucciones y tips)
                if (!panelsHidden) {
                var titleFocused by remember { mutableStateOf(false) }
                val titleScale by animateFloatAsState(if (titleFocused) 1.02f else 1f, label = "titleScale")
                Surface(
                    onClick = onOpenExerciseGuide,
                    shape = RoundedCornerShape(16.dp),
                    color = if (titleFocused) Color(0xE6133B48) else CristalGlassSurface,
                    border = BorderStroke(
                        width = if (titleFocused) 2.5.dp else 1.dp,
                        color = if (titleFocused) Color.White else CristalGlassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .scale(titleScale)
                        .focusRequester(titleCardFocus)
                        .cristalDirFocus(
                            up = topBtFocus,
                            left = FocusRequester.Cancel,
                            right = topAlexaFocus,
                            down = if (state.isResting) restSkipFocus else activeSetFocus
                        )
                        .onFocusChanged { titleFocused = it.isFocused }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = if (isShortPreview) 6.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EJERCICIO ${state.currentExerciseIndex + 1} DE ${state.totalExercises.coerceAtLeast(1)}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (titleFocused) CristalCyan else CristalTextSecondary,
                                letterSpacing = 0.8.sp
                            )
                            val mins = state.elapsedWorkoutSeconds / 60
                            val secs = state.elapsedWorkoutSeconds % 60
                            Text(
                                text = String.format(Locale.US, "%02d:%02d", mins, secs),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = CristalCyan
                            )
                        }
                        Text(
                            text = state.exerciseName.ifBlank { "Preparando ejercicio..." },
                            fontSize = if (isShortPreview) 15.sp else 17.sp,
                            fontWeight = FontWeight.Black,
                            color = CristalTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.sp
                        )
                        TvExerciseEnglishSubtitle(
                            exerciseName = state.exerciseName,
                            exerciseNameEn = state.exerciseNameEn,
                            glassStyle = true,
                            compact = true
                        )
                        TvEquipmentBadge(
                            exerciseName = state.exerciseName,
                            equipmentNames = state.equipmentNames,
                            glassStyle = true,
                            compact = true
                        )
                        val detailLine = buildString {
                            append("SERIES: ${state.totalSets}")
                            if (calculatedOneRm > 0) append("  •  1RM ESTIMADO: $calculatedOneRm kg")
                            append(if (titleFocused) "  •  OK: Ver instrucciones" else "  •  ★ Tips")
                        }
                        Text(
                            text = detailLine,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (titleFocused) CristalEmerald else CristalTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                } // fin if (!panelsHidden) tarjeta ejercicio
            }

            if (!panelsHidden) {
            // 2. ZONA CENTRAL ABIERTA DEL VIDEO (o ANILLO DE DESCANSO FLOTANTE)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (state.isResting) {
                    CristalFloatingRestOverlay(
                        restRemaining = state.restSecondsRemaining,
                        restTotal = state.restSecondsTotal,
                        nextSet = state.currentSetNumber,
                        totalSets = state.totalSets,
                        compact = true,
                        minusFocus = restMinusFocus,
                        plusFocus = restPlusFocus,
                        skipFocus = restSkipFocus,
                        upFocus = titleCardFocus,
                        downFocus = activeSetFocus,
                        onDecreaseRest = onDecreaseRest,
                        onIncreaseRest = onIncreaseRest,
                        onSkipRest = onSkipRest
                    )
                }
            }

            // 3. CONSOLA INFERIOR UNIFICADA DE CRISTAL (Vertical)
            CristalGlassCard(
                cornerRadius = if (isShortPreview) 16.dp else 22.dp,
                backgroundColor = CristalGlassSurfaceStrong,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isShortPreview) 9.dp else 12.dp,
                            vertical = if (isShortPreview) 6.dp else 11.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(consoleSpacing)
                ) {
                    // Fila 1: Progreso + Barra + Cadencia
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(0.44f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Progreso: $progressPercent%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CristalTextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x33FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFraction.coerceAtLeast(0.05f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            Brush.horizontalGradient(listOf(CristalCyan, CristalEmerald))
                                        )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(
                            text = "Cadencia: 3-1-1-0 • 3s bajada • 1s pausa",
                            fontSize = 10.sp,
                            color = CristalTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.56f)
                        )
                    }

                    // Fila 2: SERIE ACTUAL + Nodos circulares
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "SERIE ACTUAL:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CristalTextSecondary
                            )
                            Text(
                                text = "${state.currentSetNumber} / ${state.totalSets.coerceAtLeast(1)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = CristalTextPrimary
                            )
                        }

                        CristalSetStepNodes(
                            totalSets = state.totalSets,
                            currentSet = state.currentSetNumber,
                            completedSetsCount = state.completedSetsCount,
                            completedSetNumbers = state.completedSetNumbers
                        )
                    }

                    // Fila 3: Píldoras seleccionables de serie (enlazadas Arriba -> Título/Descanso, Abajo -> Steppers)
                    CristalSetPillsRow(
                        totalSets = state.totalSets,
                        currentSet = state.currentSetNumber,
                        completedSetsCount = state.completedSetsCount,
                        completedSetNumbers = state.completedSetNumbers,
                        weightKg = state.weightKg,
                        reps = state.reps,
                        activeSetFocus = activeSetFocus,
                        upFocus = if (state.isResting) restSkipFocus else titleCardFocus,
                        downFocus = weightMinusFocus,
                        onSelectSet = onSelectSet,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Fila 4: 3 Tarjetas Stepper (enlazadas Izq <-> Der, Arriba -> Series, Abajo -> Registrar)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CristalMetricStepperCard(
                            label = "REPS",
                            valueText = "${state.reps}",
                            subtitle = "±1 rep",
                            compact = true,
                            minusFocus = repsMinusFocus,
                            plusFocus = repsPlusFocus,
                            leftOfMinus = FocusRequester.Cancel,
                            rightOfPlus = weightMinusFocus,
                            upTarget = activeSetFocus,
                            downTarget = primaryActionFocusRequester,
                            onDecrease = onDecreaseReps,
                            onIncrease = onIncreaseReps,
                            modifier = Modifier.weight(1f)
                        )
                        CristalMetricStepperCard(
                            label = "CARGA (KG)",
                            valueText = String.format(Locale.US, "%.1f", state.weightKg),
                            subtitle = "±2.5 kg",
                            compact = true,
                            minusFocus = weightMinusFocus,
                            plusFocus = weightPlusFocus,
                            leftOfMinus = repsPlusFocus,
                            rightOfPlus = restStepMinusFocus,
                            upTarget = activeSetFocus,
                            downTarget = primaryActionFocusRequester,
                            onDecrease = onDecreaseWeight,
                            onIncrease = onIncreaseWeight,
                            modifier = Modifier.weight(1.08f)
                        )
                        CristalMetricStepperCard(
                            label = "DESCANSO",
                            valueText = formatCristalRest(if (state.isResting) state.restSecondsRemaining else state.restSecondsTotal),
                            subtitle = "±15 s",
                            compact = true,
                            highlightValue = state.isResting,
                            minusFocus = restStepMinusFocus,
                            plusFocus = restStepPlusFocus,
                            leftOfMinus = weightPlusFocus,
                            rightOfPlus = FocusRequester.Cancel,
                            upTarget = activeSetFocus,
                            downTarget = primaryActionFocusRequester,
                            onDecrease = onDecreaseRest,
                            onIncrease = onIncreaseRest,
                            modifier = Modifier.weight(1.08f)
                        )
                    }

                    // Fila 5: Botón Principal Esmeralda Ancho Completo
                    CristalPrimaryEmeraldButton(
                        label = if (state.isResting) "SALTAR DESCANSO" else "REGISTRAR SERIE",
                        icon = if (state.isResting) Icons.Default.SkipNext else Icons.Default.Check,
                        onClick = if (state.isResting) onSkipRest else onLogSet,
                        focusRequester = primaryActionFocusRequester,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ctaHeight)
                            .cristalDirFocus(
                                up = weightMinusFocus,
                                down = pauseFocus,
                                left = FocusRequester.Cancel,
                                right = FocusRequester.Cancel
                            )
                    )

                    // Fila 6: 5 Botones de acción (Pausar | + Serie | Ant. | Sig. | Fin)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CristalGlassActionButton(
                            icon = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            label = if (state.isPaused) "Seguir" else "Pausar",
                            accentTint = if (state.isPaused) WarningAmber else CristalTextPrimary,
                            onClick = onTogglePause,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(pauseFocus)
                                .cristalDirFocus(
                                    up = primaryActionFocusRequester,
                                    down = musicArtFocus,
                                    left = FocusRequester.Cancel,
                                    right = addSetFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.Add,
                            label = "Serie",
                            onClick = onAddSet,
                            modifier = Modifier
                                .weight(0.95f)
                                .focusRequester(addSetFocus)
                                .cristalDirFocus(
                                    up = primaryActionFocusRequester,
                                    down = musicPrevFocus,
                                    left = pauseFocus,
                                    right = prevExFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.SkipPrevious,
                            label = "Ant.",
                            onClick = onPrevExercise,
                            modifier = Modifier
                                .weight(0.95f)
                                .focusRequester(prevExFocus)
                                .cristalDirFocus(
                                    up = primaryActionFocusRequester,
                                    down = musicPlayFocus,
                                    left = addSetFocus,
                                    right = nextExFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.SkipNext,
                            label = "Sig.",
                            onClick = onNextExercise,
                            modifier = Modifier
                                .weight(0.95f)
                                .focusRequester(nextExFocus)
                                .cristalDirFocus(
                                    up = primaryActionFocusRequester,
                                    down = musicNextFocus,
                                    left = prevExFocus,
                                    right = finishFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.Flag,
                            label = "Fin",
                            accentTint = CristalEmerald,
                            onClick = onFinishWorkout,
                            modifier = Modifier
                                .weight(0.95f)
                                .focusRequester(finishFocus)
                                .cristalDirFocus(
                                    up = primaryActionFocusRequester,
                                    down = musicAppsFocus,
                                    left = nextExFocus,
                                    right = FocusRequester.Cancel
                                )
                        )
                    }

                    // Fila 7: Reproductor de Música Cristal (ancho completo, sin recortes ni botones aplastados)
                    CristalEmbeddedMusicWidget(
                        musicState = musicState,
                        btState = btState,
                        isUsingSpotifyApi = isUsingSpotifyApi,
                        compact = true,
                        artFocus = musicArtFocus,
                        prevFocus = musicPrevFocus,
                        playFocus = musicPlayFocus,
                        nextFocus = musicNextFocus,
                        speakerFocus = musicSpeakerFocus,
                        appsFocus = musicAppsFocus,
                        upFocus = pauseFocus,
                        downFocus = videoFramingFocusRequester,
                        rightExitFocus = FocusRequester.Cancel,
                        onOpenApp = {
                            if (!TvMusicControlManager.openActiveMusicAppWithoutClosing(context)) {
                                onOpenMusicApps()
                            }
                        },
                        onPrev = { TvMusicControlManager.skipPrevious(context) },
                        onPlayPause = { TvMusicControlManager.togglePlayPause(context) },
                        onNext = { TvMusicControlManager.skipNext(context) },
                        onOpenSpeakers = onOpenSpeakers,
                        onOpenApps = onOpenMusicApps,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Fila 8: Controles de pantalla y sesión (Zoom | Audio | Girar | Salir)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CristalGlassActionButton(
                            icon = Icons.Default.CropFree,
                            label = "Zoom",
                            accentTint = if (videoFramingActive) CristalEmerald else CristalCyan,
                            onClick = onOpenVideoFraming,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(videoFramingFocusRequester)
                                .cristalDirFocus(
                                    up = musicArtFocus,
                                    down = FocusRequester.Cancel,
                                    left = FocusRequester.Cancel,
                                    right = audioFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            label = "Audio",
                            accentTint = if (isSoundEnabled) CristalTextPrimary else CristalTextMuted,
                            onClick = onToggleSound,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(audioFocus)
                                .cristalDirFocus(
                                    up = musicPlayFocus,
                                    down = FocusRequester.Cancel,
                                    left = videoFramingFocusRequester,
                                    right = rotateFocusRequester
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.ScreenRotation,
                            label = "Girar",
                            accentTint = CristalCyan,
                            onClick = onRotateScreen,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(rotateFocusRequester)
                                .cristalDirFocus(
                                    up = musicNextFocus,
                                    down = FocusRequester.Cancel,
                                    left = audioFocus,
                                    right = exitFocus
                                )
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.Close,
                            label = "Salir",
                            accentTint = ErrorRed.copy(alpha = 0.9f),
                            onClick = onDisconnect,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(exitFocus)
                                .cristalDirFocus(
                                    up = musicAppsFocus,
                                    down = FocusRequester.Cancel,
                                    left = rotateFocusRequester,
                                    right = FocusRequester.Cancel
                                )
                        )
                    }
                }
            }
        }
        } // fin if (!panelsHidden) zona central + consola inferior
    }
}

// ============================================================================
// PANEL FLOTANTE EN VIVO Y CONTROLES REUTILIZABLES PARA ENCUADRE DEL VIDEO
// ============================================================================

@Composable
private fun CristalLiveVideoFramingHud(
    isVertical: Boolean,
    framing: CristalVideoFraming,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val firstFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }
    val lastRowFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(90)
        try { firstFocus.requestFocus() } catch (_: Exception) {}
    }

    CristalGlassCard(
        cornerRadius = 22.dp,
        backgroundColor = Color(0xD90C151E),
        borderColor = CristalCyan.copy(alpha = 0.85f),
        modifier = modifier
            .widthIn(min = 290.dp, max = 380.dp)
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action == AndroidKeyEvent.ACTION_UP &&
                    ev.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_BACK
                ) {
                    onDismiss()
                    true
                } else false
            }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(Icons.Default.CropFree, contentDescription = null, tint = CristalCyan, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = "AJUSTAR VIDEO DE FONDO",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = CristalTextPrimary,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = if (isVertical) "Perfil Vertical • Cambios en tiempo real"
                                   else "Perfil Horizontal • Cambios en tiempo real",
                            fontSize = 9.5.sp,
                            color = CristalCyan
                        )
                    }
                }
                Text(
                    text = "${framing.zoomPercent}%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = CristalEmerald
                )
            }

            CristalVideoFramingControlPad(
                isVertical = isVertical,
                framing = framing,
                firstFocusRequester = firstFocus,
                lastRowFocusRequester = lastRowFocus,
                downOfLastRow = doneFocus,
                showPreview = false,
                onZoomOut = { TvThemeManager.adjustCristalVideoZoom(context, isVertical, -0.10f) },
                onZoomIn = { TvThemeManager.adjustCristalVideoZoom(context, isVertical, 0.10f) },
                onMoveUp = { TvThemeManager.moveCristalVideo(context, isVertical, 0f, -0.05f) },
                onMoveDown = { TvThemeManager.moveCristalVideo(context, isVertical, 0f, 0.05f) },
                onMoveLeft = { TvThemeManager.moveCristalVideo(context, isVertical, -0.05f, 0f) },
                onMoveRight = { TvThemeManager.moveCristalVideo(context, isVertical, 0.05f, 0f) },
                onToggleFill = { TvThemeManager.toggleCristalVideoFillMode(context, isVertical) },
                onReset = { TvThemeManager.resetCristalVideoFraming(context, isVertical) }
            )

            CristalPrimaryEmeraldButton(
                label = "LISTO (GUARDADO)",
                icon = Icons.Default.Check,
                onClick = onDismiss,
                focusRequester = doneFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .cristalDirFocus(up = lastRowFocus)
            )
        }
    }
}

/**
 * Controles reutilizables (usados tanto en Ajustes y Temas de TV como en el HUD en vivo de Cristal)
 * para agrandar, achicar, mover (arriba/abajo/izquierda/derecha), alternar encuadre y restablecer.
 */
@Composable
fun CristalVideoFramingControlPad(
    isVertical: Boolean,
    framing: CristalVideoFraming,
    firstFocusRequester: FocusRequester? = null,
    lastRowFocusRequester: FocusRequester? = null,
    downOfLastRow: FocusRequester? = null,
    showPreview: Boolean = true,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onToggleFill: () -> Unit,
    onReset: () -> Unit
) {
    val zoomOutFocus = firstFocusRequester ?: remember { FocusRequester() }
    val zoomInFocus = remember { FocusRequester() }
    val moveLeftFocus = remember { FocusRequester() }
    val moveUpFocus = remember { FocusRequester() }
    val moveDownFocus = remember { FocusRequester() }
    val moveRightFocus = remember { FocusRequester() }
    val fillModeFocus = lastRowFocusRequester ?: remember { FocusRequester() }
    val resetFocus = remember { FocusRequester() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showPreview) {
            // Vista previa proporcional del video dentro del marco de TV
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isVertical) 128.dp else 94.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF070C12))
                    .border(1.dp, CristalCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                val frameW = if (isVertical) 66.dp else 148.dp
                val frameH = if (isVertical) 114.dp else 82.dp
                Box(
                    modifier = Modifier
                        .size(width = frameW, height = frameH)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF0E1822))
                        .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(6.dp))
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize(if (framing.fillScreen) 1f else 0.78f)
                            .graphicsLayer {
                                scaleX = framing.scale
                                scaleY = framing.scale
                                translationX = size.width * framing.offsetX
                                translationY = size.height * framing.offsetY
                            }
                            .background(
                                Brush.linearGradient(
                                    listOf(CristalCyan.copy(alpha = 0.35f), CristalEmerald.copy(alpha = 0.35f))
                                )
                            )
                            .border(1.5.dp, CristalEmerald, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = null,
                            tint = CristalTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "Zoom ${framing.zoomPercent}% • X ${framing.offsetXPercent}% • Y ${framing.offsetYPercent}%",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = CristalTextSecondary,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                )
            }
        }

        // Fila 1: Tamaño (Achicar / Agrandar)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CristalGlassActionButton(
                icon = Icons.Default.ZoomOut,
                label = "Achicar (−)",
                accentTint = CristalCyan,
                onClick = onZoomOut,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(zoomOutFocus)
                    .cristalDirFocus(right = zoomInFocus, down = moveLeftFocus)
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CristalGlassTile,
                border = BorderStroke(1.dp, CristalGlassBorderSoft),
                modifier = Modifier.height(34.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${framing.zoomPercent}%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = CristalEmerald
                    )
                }
            }
            CristalGlassActionButton(
                icon = Icons.Default.ZoomIn,
                label = "Agrandar (+)",
                accentTint = CristalEmerald,
                onClick = onZoomIn,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(zoomInFocus)
                    .cristalDirFocus(left = zoomOutFocus, down = moveRightFocus)
            )
        }

        // Fila 2: Posición (Izquierda / Subir / Bajar / Derecha)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CristalGlassActionButton(
                icon = Icons.Default.ChevronLeft,
                label = "Izq.",
                onClick = onMoveLeft,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(moveLeftFocus)
                    .cristalDirFocus(up = zoomOutFocus, right = moveUpFocus, down = fillModeFocus)
            )
            CristalGlassActionButton(
                icon = Icons.Default.KeyboardArrowUp,
                label = "Subir",
                onClick = onMoveUp,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(moveUpFocus)
                    .cristalDirFocus(up = zoomOutFocus, left = moveLeftFocus, right = moveDownFocus, down = fillModeFocus)
            )
            CristalGlassActionButton(
                icon = Icons.Default.KeyboardArrowDown,
                label = "Bajar",
                onClick = onMoveDown,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(moveDownFocus)
                    .cristalDirFocus(up = zoomInFocus, left = moveUpFocus, right = moveRightFocus, down = resetFocus)
            )
            CristalGlassActionButton(
                icon = Icons.Default.ChevronRight,
                label = "Der.",
                onClick = onMoveRight,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .focusRequester(moveRightFocus)
                    .cristalDirFocus(up = zoomInFocus, left = moveDownFocus, down = resetFocus)
            )
        }

        // Fila 3: Modo de ajuste (Llenar / Completo) + Restablecer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CristalGlassActionButton(
                icon = if (framing.fillScreen) Icons.Default.Fullscreen else Icons.Default.FitScreen,
                label = if (framing.fillScreen) "Encuadre: Llenar" else "Encuadre: Completo",
                accentTint = CristalCyan,
                onClick = onToggleFill,
                modifier = Modifier
                    .weight(1.25f)
                    .height(34.dp)
                    .focusRequester(fillModeFocus)
                    .cristalDirFocus(up = moveUpFocus, right = resetFocus, down = downOfLastRow)
            )
            CristalGlassActionButton(
                icon = Icons.Default.RestartAlt,
                label = "Centrar",
                accentTint = WarningAmber,
                onClick = onReset,
                modifier = Modifier
                    .weight(0.85f)
                    .height(34.dp)
                    .focusRequester(resetFocus)
                    .cristalDirFocus(up = moveDownFocus, left = fillModeFocus, down = downOfLastRow)
            )
        }
    }
}

// ============================================================================
// COMPONENTES CRISTAL REUTILIZABLES (ALTO CONTRASTE DE FOCO D-PAD)
// ============================================================================

@Composable
private fun CristalGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    backgroundColor: Color = CristalGlassSurface,
    borderColor: Color = CristalGlassBorder,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        backgroundColor.copy(alpha = (backgroundColor.alpha + 0.06f).coerceAtMost(0.95f)),
                        backgroundColor
                    )
                )
            )
            .border(1.dp, borderColor, shape),
        content = content
    )
}

@Composable
private fun CristalMiniProgressRing(
    progress: Float,
    percent: Int,
    size: Dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .aspectRatio(1f, matchHeightConstraintsFirst = true),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 3.dp.toPx()
            val diameter = (minOf(this.size.width, this.size.height) - strokeWidth).coerceAtLeast(1f)
            val topLeft = Offset(
                (this.size.width - diameter) / 2f,
                (this.size.height - diameter) / 2f
            )
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = Color(0x33FFFFFF),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(CristalCyan, CristalEmerald, CristalCyan)),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0.05f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$percent%",
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Black,
            color = CristalTextPrimary
        )
    }
}

@Composable
private fun CristalSetStepNodes(
    totalSets: Int,
    currentSet: Int,
    completedSetsCount: Int,
    completedSetNumbers: List<Int>
) {
    val safeTotal = totalSets.coerceIn(1, 8)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (s in 1..safeTotal) {
            val isCompleted = if (completedSetNumbers.isNotEmpty()) {
                completedSetNumbers.contains(s)
            } else {
                s <= completedSetsCount
            }
            val isActive = s == currentSet
            Box(
                modifier = Modifier
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActive -> Color(0x3316D6DF)
                            isCompleted -> Color(0x3300F28B)
                            else -> Color(0x22FFFFFF)
                        }
                    )
                    .border(
                        width = if (isActive) 1.8.dp else 1.dp,
                        color = when {
                            isActive -> CristalCyan
                            isCompleted -> CristalEmerald
                            else -> Color(0x40FFFFFF)
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$s",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isActive -> CristalCyan
                        isCompleted -> CristalEmerald
                        else -> CristalTextSecondary
                    }
                )
            }
            if (s < safeTotal) {
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(1.2.dp)
                        .background(
                            if (isCompleted) CristalEmerald.copy(alpha = 0.65f) else Color(0x33FFFFFF)
                        )
                )
            }
        }
    }
}

/**
 * Fila de píldoras de series sin trampa de foco LazyRow:
 * permite navegar suavemente S1 <-> S2 <-> ... <-> Sn y salir limpio con Arriba / Abajo / Izquierda.
 */
@Composable
private fun CristalSetPillsRow(
    totalSets: Int,
    currentSet: Int,
    completedSetsCount: Int,
    completedSetNumbers: List<Int>,
    weightKg: Double,
    reps: Int,
    activeSetFocus: FocusRequester,
    upFocus: FocusRequester? = null,
    downFocus: FocusRequester? = null,
    leftEdgeFocus: FocusRequester? = null,
    onSelectSet: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTotal = totalSets.coerceIn(1, 12)
    val scrollState = rememberScrollState()
    val requesters = remember(safeTotal) { List(safeTotal) { FocusRequester() } }
    val activeIdx = (currentSet - 1).coerceIn(0, safeTotal - 1)

    Row(
        modifier = modifier.horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (idx in 0 until safeTotal) {
            val setNum = idx + 1
            val isActive = idx == activeIdx
            val isCompleted = if (completedSetNumbers.isNotEmpty()) {
                completedSetNumbers.contains(setNum)
            } else {
                setNum <= completedSetsCount
            }
            var isFocused by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(if (isFocused) 1.07f else 1f, label = "setPillScale")

            val pillShape = RoundedCornerShape(10.dp)
            val weightText = if (weightKg % 1.0 == 0.0) "${weightKg.toInt()}kg" else String.format(Locale.US, "%.1fkg", weightKg)

            val prevReq = if (idx > 0) requesters[idx - 1] else (leftEdgeFocus ?: FocusRequester.Cancel)
            val nextReq = if (idx < safeTotal - 1) requesters[idx + 1] else FocusRequester.Cancel

            Surface(
                onClick = { onSelectSet(setNum) },
                shape = pillShape,
                color = when {
                    isFocused && !isActive -> CristalCyan
                    isActive -> Color.Transparent
                    else -> CristalGlassPill
                },
                border = BorderStroke(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = when {
                        isFocused -> Color.White
                        isActive -> CristalEmerald
                        isCompleted -> CristalEmerald.copy(alpha = 0.45f)
                        else -> CristalGlassBorder
                    }
                ),
                modifier = Modifier
                    .height(29.dp)
                    .scale(scale)
                    .focusRequester(requesters[idx])
                    .then(if (isActive) Modifier.focusRequester(activeSetFocus) else Modifier)
                    .cristalDirFocus(
                        up = upFocus,
                        down = downFocus,
                        left = prevReq,
                        right = nextReq
                    )
                    .onFocusChanged { isFocused = it.isFocused }
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isActive) {
                                Modifier.background(
                                    Brush.horizontalGradient(listOf(CristalCyan, CristalEmerald))
                                )
                            } else Modifier
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isActive) {
                            Text(
                                text = "S$setNum • ACTIVA • $weightText • ${reps}reps",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = CristalOnEmerald,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                text = "S$setNum",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isFocused) CristalOnEmerald else CristalTextPrimary,
                                maxLines = 1
                            )
                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (isFocused) CristalOnEmerald else CristalEmerald,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CristalMetricStepperCard(
    label: String,
    valueText: String,
    subtitle: String,
    unitSuffix: String? = null,
    compact: Boolean = false,
    highlightValue: Boolean = false,
    minusFocus: FocusRequester,
    plusFocus: FocusRequester,
    leftOfMinus: FocusRequester? = null,
    rightOfPlus: FocusRequester? = null,
    upTarget: FocusRequester? = null,
    downTarget: FocusRequester? = null,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    CristalGlassCard(
        cornerRadius = 15.dp,
        backgroundColor = CristalGlassTile,
        borderColor = if (highlightValue) CristalCyan.copy(alpha = 0.7f) else CristalGlassBorderSoft,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = if (compact) 5.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = if (highlightValue) CristalCyan else CristalTextSecondary,
                maxLines = 1
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CristalCircleStepButton(
                    symbol = "−",
                    onClick = onDecrease,
                    size = 24.dp,
                    modifier = Modifier
                        .focusRequester(minusFocus)
                        .cristalDirFocus(
                            right = plusFocus,
                            left = leftOfMinus,
                            up = upTarget,
                            down = downTarget
                        )
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = valueText,
                        fontSize = if (compact) 17.sp else 18.sp,
                        fontWeight = FontWeight.Black,
                        color = if (highlightValue) CristalCyan else CristalTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (!unitSuffix.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = unitSuffix,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = CristalTextSecondary,
                            modifier = Modifier.padding(bottom = 2.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                CristalCircleStepButton(
                    symbol = "+",
                    onClick = onIncrease,
                    size = 24.dp,
                    modifier = Modifier
                        .focusRequester(plusFocus)
                        .cristalDirFocus(
                            left = minusFocus,
                            right = rightOfPlus,
                            up = upTarget,
                            down = downTarget
                        )
                )
            }
            Text(
                text = subtitle,
                fontSize = 9.sp,
                color = CristalTextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CristalCircleStepButton(
    symbol: String,
    onClick: () -> Unit,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.18f else 1f, label = "stepBtnScale")
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (focused) CristalCyan else Color(0x38FFFFFF),
        border = BorderStroke(
            width = if (focused) 2.2.dp else 1.dp,
            color = if (focused) Color.White else CristalGlassBorderSoft
        ),
        modifier = modifier
            .size(size)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = if (focused) CristalOnEmerald else CristalTextPrimary
            )
        }
    }
}

@Composable
private fun CristalPrimaryEmeraldButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.035f else 1f, label = "ctaScale")
    val shape = RoundedCornerShape(13.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            width = if (focused) 3.dp else 1.dp,
            color = if (focused) Color.White else Color(0x8899FFD4)
        ),
        modifier = modifier
            .scale(scale)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = if (focused) {
                            listOf(Color(0xFF28FFA5), Color(0xFF55FFBA), Color(0xFF16F0DF))
                        } else {
                            listOf(Color(0xFF00E488), CristalEmerald, Color(0xFF22FF9E))
                        }
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CristalOnEmerald,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    color = CristalOnEmerald,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CristalGlassActionButton(
    icon: ImageVector,
    label: String,
    accentTint: Color = CristalTextPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "actBtnScale")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (focused) CristalCyan else CristalGlassPill,
        border = BorderStroke(
            width = if (focused) 2.5.dp else 1.dp,
            color = if (focused) Color.White else CristalGlassBorderSoft
        ),
        modifier = modifier
            .height(31.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (focused) CristalOnEmerald else accentTint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                color = if (focused) CristalOnEmerald else CristalTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CristalEmbeddedMusicWidget(
    musicState: TvMusicPlaybackState,
    btState: TvBluetoothAudioUiState,
    isUsingSpotifyApi: Boolean,
    compact: Boolean,
    artFocus: FocusRequester,
    prevFocus: FocusRequester,
    playFocus: FocusRequester,
    nextFocus: FocusRequester,
    speakerFocus: FocusRequester,
    appsFocus: FocusRequester,
    upFocus: FocusRequester,
    downFocus: FocusRequester = FocusRequester.Cancel,
    rightExitFocus: FocusRequester,
    onOpenApp: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenSpeakers: () -> Unit,
    onOpenApps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFromPhone = musicState.activeOrigin == "mobile"
    val titleText = musicState.title?.takeIf { it.isNotBlank() } ?: "Música"
    val artistText = when {
        !musicState.artist.isNullOrBlank() -> {
            val appPrefix = musicState.sourceAppName?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
            "$appPrefix${musicState.artist}"
        }
        !musicState.sourceAppName.isNullOrBlank() -> musicState.sourceAppName!!
        else -> "Spotify • YouTube Music"
    }
    val deviceLabel = when {
        isUsingSpotifyApi && !musicState.spotifyDeviceName.isNullOrBlank() -> musicState.spotifyDeviceName!!
        !btState.connectedDeviceName.isNullOrBlank() -> btState.connectedDeviceName!!
        !musicState.spotifyDeviceName.isNullOrBlank() -> musicState.spotifyDeviceName!!
        isFromPhone -> "Celular"
        else -> "Android TV"
    }
    val deviceIcon = when {
        isUsingSpotifyApi && !musicState.spotifyDeviceName.isNullOrBlank() -> Icons.Default.Speaker
        !btState.connectedDeviceName.isNullOrBlank() -> Icons.Default.BluetoothConnected
        isFromPhone -> Icons.Default.Smartphone
        else -> Icons.Default.Tv
    }
    val deviceColor = when {
        isUsingSpotifyApi -> CristalSpotifyGreen
        !btState.connectedDeviceName.isNullOrBlank() -> CristalEmerald
        else -> CristalCyan
    }
    val subscriptionWidget by TvTrainingRepository.userSubscription.collectAsState()
    val hasSpeakerBtn = subscriptionWidget.features.allowSpotifyIntegration && musicState.isSpotifyApiConnected

    CristalGlassCard(
        cornerRadius = 14.dp,
        backgroundColor = CristalGlassTile,
        borderColor = if (isUsingSpotifyApi) CristalSpotifyGreen.copy(alpha = 0.6f) else CristalGlassBorderSoft,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // FILA 1 compacta: Carátula + Título/Dispositivo + Artista (marquee suave, sin "...")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                var artFocused by remember { mutableStateOf(false) }
                val artScale by animateFloatAsState(if (artFocused) 1.08f else 1f, label = "artScale")
                Surface(
                    onClick = onOpenApp,
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0x3316D6DF),
                    border = BorderStroke(
                        width = if (artFocused) 2.5.dp else 1.dp,
                        color = if (artFocused) Color.White else CristalGlassBorderSoft
                    ),
                    modifier = Modifier
                        .size(if (compact) 30.dp else 32.dp)
                        .scale(artScale)
                        .focusRequester(artFocus)
                        .cristalDirFocus(
                            up = upFocus,
                            down = prevFocus,
                            left = FocusRequester.Cancel,
                            right = rightExitFocus
                        )
                        .onFocusChanged { artFocused = it.isFocused }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val bmp = musicState.artwork
                        when {
                            bmp != null -> Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = titleText,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            !musicState.artworkUrl.isNullOrBlank() -> AsyncImage(
                                model = musicState.artworkUrl,
                                contentDescription = titleText,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = CristalCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = titleText,
                            fontSize = if (compact) 10.5.sp else 11.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CristalTextPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f)
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .widthIn(max = 110.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(deviceColor.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = deviceIcon,
                                contentDescription = null,
                                tint = deviceColor,
                                modifier = Modifier.size(9.dp)
                            )
                            Text(
                                text = deviceLabel,
                                fontSize = 7.8.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = deviceColor,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                            )
                        }
                        if (isUsingSpotifyApi) {
                            Text(
                                text = "API",
                                fontSize = 7.5.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = CristalSpotifyGreen,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CristalSpotifyGreen.copy(alpha = 0.22f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = artistText,
                        fontSize = if (compact) 9.sp else 9.5.sp,
                        lineHeight = 10.5.sp,
                        color = if (musicState.isPlaying) CristalCyan else CristalTextSecondary,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }

            // FILA 2 compacta: Controles de reproducción y acciones bien espaciados
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CristalTinyIconButton(
                        icon = Icons.Default.SkipPrevious,
                        contentDescription = "Anterior",
                        onClick = onPrev,
                        modifier = Modifier
                            .focusRequester(prevFocus)
                            .cristalDirFocus(up = artFocus, down = downFocus, left = FocusRequester.Cancel, right = playFocus)
                    )
                    CristalTinyIconButton(
                        icon = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (musicState.isPlaying) "Pausar" else "Reproducir",
                        tint = CristalEmerald,
                        onClick = onPlayPause,
                        modifier = Modifier
                            .focusRequester(playFocus)
                            .cristalDirFocus(up = artFocus, down = downFocus, left = prevFocus, right = nextFocus)
                    )
                    CristalTinyIconButton(
                        icon = Icons.Default.SkipNext,
                        contentDescription = "Siguiente",
                        onClick = onNext,
                        modifier = Modifier
                            .focusRequester(nextFocus)
                            .cristalDirFocus(
                                up = artFocus,
                                down = downFocus,
                                left = playFocus,
                                right = if (hasSpeakerBtn) speakerFocus else appsFocus
                            )
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasSpeakerBtn) {
                        CristalTinyIconButton(
                            icon = Icons.Default.SpeakerGroup,
                            contentDescription = "Parlante Spotify",
                            tint = CristalSpotifyGreen,
                            onClick = onOpenSpeakers,
                            modifier = Modifier
                                .focusRequester(speakerFocus)
                                .cristalDirFocus(up = artFocus, down = downFocus, left = nextFocus, right = appsFocus)
                        )
                    }
                    CristalTinyIconButton(
                        icon = Icons.Default.LibraryMusic,
                        contentDescription = "Apps de música",
                        tint = CristalCyan,
                        onClick = onOpenApps,
                        modifier = Modifier
                            .focusRequester(appsFocus)
                            .cristalDirFocus(
                                up = artFocus,
                                down = downFocus,
                                left = if (hasSpeakerBtn) speakerFocus else nextFocus,
                                right = rightExitFocus
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun CristalTinyIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = CristalTextPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.18f else 1f, label = "tinyScale")
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (focused) CristalCyan else Color(0x26FFFFFF),
        border = if (focused) BorderStroke(2.dp, Color.White) else null,
        modifier = modifier
            .size(26.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (focused) CristalOnEmerald else tint,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CristalBluetoothIconButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.18f else 1f, label = "btScale")
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var longTriggered by remember { mutableStateOf(false) }

    val tint = when {
        focused -> CristalOnEmerald
        isConnected -> CristalEmerald
        isConnecting -> WarningAmber
        else -> CristalTextPrimary
    }

    Box(
        modifier = modifier
            .size(26.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(if (focused) CristalCyan else Color(0x24FFFFFF))
            .border(
                width = if (focused) 2.2.dp else 0.8.dp,
                color = if (focused) Color.White else CristalGlassBorderSoft,
                shape = CircleShape
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val isCenter = native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
                    native.keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isCenter) return@onPreviewKeyEvent false
                when (native.action) {
                    AndroidKeyEvent.ACTION_DOWN -> {
                        if (native.repeatCount == 0) {
                            longTriggered = false
                            holdJob?.cancel()
                            holdJob = scope.launch {
                                delay(550)
                                longTriggered = true
                                onLongClick()
                            }
                        }
                        true
                    }
                    AndroidKeyEvent.ACTION_UP -> {
                        holdJob?.cancel()
                        holdJob = null
                        if (!longTriggered) onClick()
                        true
                    }
                    else -> false
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
            contentDescription = "Bluetooth",
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun CristalFloatingRestOverlay(
    restRemaining: Int,
    restTotal: Int,
    nextSet: Int,
    totalSets: Int,
    compact: Boolean,
    minusFocus: FocusRequester,
    plusFocus: FocusRequester,
    skipFocus: FocusRequester,
    upFocus: FocusRequester,
    downFocus: FocusRequester,
    onDecreaseRest: () -> Unit,
    onIncreaseRest: () -> Unit,
    onSkipRest: () -> Unit
) {
    val safeTotal = restTotal.coerceAtLeast(1)
    val fraction = (restRemaining.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)

    CristalGlassCard(
        cornerRadius = 24.dp,
        backgroundColor = Color(0xD90D1821),
        borderColor = CristalCyan.copy(alpha = 0.72f)
    ) {
        if (!compact) {
            // HORIZONTAL 16:9: Anillo circular perfecto grande a la izquierda + info y controles a la derecha
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CristalPerfectCircleRestGauge(
                    secondsRemaining = restRemaining,
                    secondsTotal = safeTotal,
                    fraction = fraction,
                    ringSize = 116.dp
                )

                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "DESCANSO ACTIVO",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.1.sp,
                            color = CristalCyan,
                            maxLines = 1
                        )
                        Text(
                            text = "Siguiente: Serie $nextSet de $totalSets",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = CristalTextPrimary,
                            maxLines = 1
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CristalGlassActionButton(
                            icon = Icons.Default.Remove,
                            label = "-15s",
                            onClick = onDecreaseRest,
                            modifier = Modifier
                                .width(74.dp)
                                .focusRequester(minusFocus)
                                .cristalDirFocus(up = upFocus, down = downFocus, left = FocusRequester.Cancel, right = plusFocus)
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.Add,
                            label = "+15s",
                            onClick = onIncreaseRest,
                            modifier = Modifier
                                .width(74.dp)
                                .focusRequester(plusFocus)
                                .cristalDirFocus(up = upFocus, down = downFocus, left = minusFocus, right = skipFocus)
                        )
                        CristalGlassActionButton(
                            icon = Icons.Default.SkipNext,
                            label = "Saltar",
                            accentTint = CristalEmerald,
                            onClick = onSkipRest,
                            modifier = Modifier
                                .width(86.dp)
                                .focusRequester(skipFocus)
                                .cristalDirFocus(up = upFocus, down = downFocus, left = plusFocus, right = FocusRequester.Cancel)
                        )
                    }
                }
            }
        } else {
            // VERTICAL: Columna centrada con círculo perfecto amplio y controles debajo
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "DESCANSO • SIGUIENTE SERIE $nextSet / $totalSets",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.9.sp,
                    color = CristalCyan,
                    maxLines = 1
                )

                CristalPerfectCircleRestGauge(
                    secondsRemaining = restRemaining,
                    secondsTotal = safeTotal,
                    fraction = fraction,
                    ringSize = 132.dp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CristalGlassActionButton(
                        icon = Icons.Default.Remove,
                        label = "-15s",
                        onClick = onDecreaseRest,
                        modifier = Modifier
                            .width(74.dp)
                            .focusRequester(minusFocus)
                            .cristalDirFocus(up = upFocus, down = downFocus, right = plusFocus)
                    )
                    CristalGlassActionButton(
                        icon = Icons.Default.Add,
                        label = "+15s",
                        onClick = onIncreaseRest,
                        modifier = Modifier
                            .width(74.dp)
                            .focusRequester(plusFocus)
                            .cristalDirFocus(up = upFocus, down = downFocus, left = minusFocus, right = skipFocus)
                    )
                    CristalGlassActionButton(
                        icon = Icons.Default.SkipNext,
                        label = "Saltar",
                        accentTint = CristalEmerald,
                        onClick = onSkipRest,
                        modifier = Modifier
                            .width(86.dp)
                            .focusRequester(skipFocus)
                            .cristalDirFocus(up = upFocus, down = downFocus, left = plusFocus)
                    )
                }
            }
        }
    }
}

@Composable
private fun CristalPerfectCircleRestGauge(
    secondsRemaining: Int,
    secondsTotal: Int,
    fraction: Float,
    ringSize: Dp
) {
    Box(
        modifier = Modifier
            .requiredSize(ringSize)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 7.5.dp.toPx()
            val diameter = (minOf(size.width, size.height) - stroke).coerceAtLeast(1f)
            val topLeft = Offset(
                (size.width - diameter) / 2f,
                (size.height - diameter) / 2f
            )
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = Color(0x30FFFFFF),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(CristalCyan, CristalEmerald, CristalCyan)),
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatCristalRest(secondsRemaining),
                fontSize = 25.sp,
                fontWeight = FontWeight.Black,
                color = CristalTextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "de ${formatCristalRest(secondsTotal)}",
                fontSize = 10.sp,
                color = CristalTextSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Mapea direcciones lógicas de navegación D-Pad (Arriba/Abajo/Izquierda/Derecha visuales)
 * al remapeo físico de KeyEvents que aplica MainActivity según la rotación de pantalla
 * (Horizontal 0°, Horizontal Invertido 180°, Vertical 90°, Vertical 270° y Vertical Preview).
 */
@Composable
private fun Modifier.cristalDirFocus(
    up: FocusRequester? = null,
    down: FocusRequester? = null,
    left: FocusRequester? = null,
    right: FocusRequester? = null
): Modifier {
    val orientation = LocalTvOrientation.current
    return this.focusProperties {
        when (orientation) {
            TvDisplayOrientation.HORIZONTAL_REVERSE -> {
                if (up != null) this.down = up
                if (down != null) this.up = down
                if (left != null) this.right = left
                if (right != null) this.left = right
            }
            TvDisplayOrientation.VERTICAL_90 -> {
                if (up != null) this.right = up
                if (down != null) this.left = down
                if (left != null) this.up = left
                if (right != null) this.down = right
            }
            TvDisplayOrientation.VERTICAL_270 -> {
                if (up != null) this.left = up
                if (down != null) this.right = down
                if (left != null) this.down = left
                if (right != null) this.up = right
            }
            else -> {
                if (up != null) this.up = up
                if (down != null) this.down = down
                if (left != null) this.left = left
                if (right != null) this.right = right
            }
        }
    }
}

@Composable
private fun rememberCristalPulseAlpha(): Float {
    val infiniteTransition = rememberInfiniteTransition(label = "cristal_pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cristalPulseAlpha"
    )
    return alpha
}

private fun formatCristalRest(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

private fun formatCurrentWallClock(): String {
    return try {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    } catch (_: Exception) {
        "--:--"
    }
}
