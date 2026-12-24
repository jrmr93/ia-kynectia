package com.kynectia.tv.ui.common

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.tv.data.SpotifyDeviceItem
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import com.kynectia.tv.music.TvBluetoothAudioManager
import com.kynectia.tv.music.TvMusicControlManager
import com.kynectia.tv.music.TvMusicControlTarget
import com.kynectia.tv.theme.*
import com.kynectia.tv.ui.workout.TvRemoteActionButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SpotifyGreen = Color(0xFF1DB954)

/**
 * Barra musical universal SIEMPRE VISIBLE en todas las pantallas de Android TV
 * (Catálogo, Modo Monitor, Modo Local, Entrenamiento en Vivo y Emparejamiento).
 * - En orientación vertical: panel más alto, elevado y de 2 filas (carátula grande + barra completa de controles).
 * - Incluye botón Bluetooth: pulsación corta fuerza conexión al dispositivo predeterminado;
 *   mantener pulsado abre el panel orientado para escanear, vincular y elegir el predeterminado.
 */
@Composable
fun TvPersistentMusicBar(
    isCompact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val musicState by TvMusicControlManager.state.collectAsState()
    val controlTarget by TvMusicControlManager.controlTarget.collectAsState()
    val btState by TvBluetoothAudioManager.state.collectAsState()
    val isDeveloper by TvTrainingRepository.isDeveloperAccount.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()
    if (!isLocalOnly && !subscription.features.allowMusicPlayer) {
        return
    }
    var showFullMusicDialog by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showSpeakerPickerDialog by remember { mutableStateOf(false) }
    var showAlexaDialog by remember { mutableStateOf(false) }

    val allowSpotifyApi = isLocalOnly || subscription.features.allowSpotifyIntegration
    val isUsingSpotifyApi = allowSpotifyApi && (musicState.isSpotifyConnectActive ||
        (controlTarget == TvMusicControlTarget.SPOTIFY_API && musicState.isSpotifyApiConnected))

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

    LaunchedEffect(Unit) {
        TvBluetoothAudioManager.refreshState(context)
        while (true) {
            TvMusicControlManager.refreshState(context)
            TvBluetoothAudioManager.refreshState(context)
            delay(2000)
        }
    }

    val handleBluetoothShortPress: () -> Unit = {
        if (!TvBluetoothAudioManager.hasPermissions(context)) {
            btPermissionLauncher.launch(TvBluetoothAudioManager.requiredPermissions())
        } else {
            val handled = TvBluetoothAudioManager.forceConnectDefault(context)
            if (!handled) {
                showBluetoothDialog = true
            }
        }
    }

    val handleBluetoothLongPress: () -> Unit = {
        showBluetoothDialog = true
    }

    val isFromPhone = musicState.activeOrigin == "mobile"
    val titleText = musicState.title ?: "Música de Entrenamiento"
    val subtitleText = when {
        !musicState.artist.isNullOrBlank() -> {
            val app = musicState.sourceAppName?.let { "$it • " } ?: ""
            "$app${musicState.artist}"
        }
        musicState.isPlaying -> "${musicState.sourceAppName ?: "Spotify / YouTube / Apple Music"} • Reproduciendo"
        else -> "Spotify • Apple Music • YouTube Music"
    }

    if (isCompact) {
        // DISEÑO VERTICAL MEJORADO: Panel más alto, espaciado y mejor ubicado en la zona inferior
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(DarkBackground)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = DarkSurface,
                border = BorderStroke(
                    1.5.dp,
                    if (musicState.isPlaying) CianTech.copy(alpha = 0.65f) else DarkBorder
                ),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Fila 1: Carátula grande (56dp) + Título + Artista + Badge origen + Estado Bluetooth
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Carátula seleccionable con D-Pad OK -> abre la app de música sin cerrar Kynectia TV
                        var isVertArtFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = {
                                if (!TvMusicControlManager.openActiveMusicAppWithoutClosing(context)) {
                                    showFullMusicDialog = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isFromPhone) Color(0x2E2563EB) else KynectiaLime.copy(alpha = 0.18f),
                            border = BorderStroke(
                                width = if (isVertArtFocused) 2.5.dp else 1.dp,
                                color = if (isVertArtFocused) Color.White else CianTech.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .size(56.dp)
                                .onFocusChanged { isVertArtFocused = it.isFocused }
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    musicState.artwork != null -> Image(
                                        bitmap = musicState.artwork!!.asImageBitmap(),
                                        contentDescription = "Abrir app de música ($titleText)",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    !musicState.artworkUrl.isNullOrBlank() -> AsyncImage(
                                        model = musicState.artworkUrl,
                                        contentDescription = "Abrir app de música ($titleText)",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    else -> Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = "Abrir app de música",
                                        tint = CianTech,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(3.dp)
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isVertArtFocused) KynectiaBlue else Color(0xCC08142C)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = null,
                                        tint = if (isVertArtFocused) Color.White else CianTech,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = titleText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isUsingSpotifyApi) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SpotifyGreen.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.7f))
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SpeakerGroup,
                                                contentDescription = null,
                                                tint = SpotifyGreen,
                                                modifier = Modifier.size(10.dp)
                                            )
                                            Text(
                                                text = "API SPOTIFY",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black,
                                                color = SpotifyGreen
                                            )
                                        }
                                    }
                                } else if (musicState.isPlaying || !musicState.title.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isFromPhone) Color(0x2E2563EB) else Color(0x2EF59E0B)
                                    ) {
                                        Text(
                                            text = if (isFromPhone) "CELULAR" else "TV",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            color = if (isFromPhone) CianTech else KynectiaOrange,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = subtitleText,
                                fontSize = 12.sp,
                                color = if (musicState.isPlaying) CianTech else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            val btInfoLine = when {
                                !btState.statusMessage.isNullOrBlank() -> btState.statusMessage
                                btState.connectedDeviceName != null -> "BT conectado: ${btState.connectedDeviceName}"
                                btState.defaultDeviceName != null -> "BT predeterminado: ${btState.defaultDeviceName} (mantén OK para cambiar)"
                                else -> "Bluetooth: mantén pulsado BT para vincular audio"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (btState.connectedDeviceName != null) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                                    contentDescription = null,
                                    tint = if (btState.connectedDeviceName != null) SuccessGreen else TextMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = btInfoLine ?: "",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (btState.connectedDeviceName != null) SuccessGreen else TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Fila 2: Controles D-Pad amplios y cómodos (Ant., Play/Pausa, Sig., BT, Apps)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvRemoteActionButton(
                            icon = Icons.Default.SkipPrevious,
                            label = "Ant.",
                            compact = true,
                            onClick = { TvMusicControlManager.skipPrevious(context) },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        )
                        TvRemoteActionButton(
                            icon = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            label = if (musicState.isPlaying) "Pausa" else "Play",
                            isPrimary = true,
                            compact = true,
                            onClick = { TvMusicControlManager.togglePlayPause(context) },
                            modifier = Modifier
                                .weight(1.25f)
                                .height(42.dp)
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.SkipNext,
                            label = "Sig.",
                            compact = true,
                            onClick = { TvMusicControlManager.skipNext(context) },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        )
                        TvBluetoothHoldButton(
                            isConnected = btState.connectedDeviceName != null,
                            isConnecting = btState.isConnecting,
                            label = "BT",
                            compact = true,
                            onClick = handleBluetoothShortPress,
                            onLongClick = handleBluetoothLongPress,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        )
                        if (allowSpotifyApi && musicState.isSpotifyApiConnected) {
                            TvRemoteActionButton(
                                icon = Icons.Default.SpeakerGroup,
                                label = "Parl.",
                                contentColor = SpotifyGreen,
                                compact = true,
                                onClick = { showSpeakerPickerDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            )
                        }
                        TvRemoteActionButton(
                            icon = Icons.Default.LibraryMusic,
                            label = "Apps",
                            contentColor = CianTech,
                            compact = true,
                            onClick = { showFullMusicDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.RecordVoiceOver,
                            label = "Alexa",
                            contentColor = AlexaAccentCyan,
                            compact = true,
                            onClick = { showAlexaDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        )
                    }
                }
            }
        }
    } else {
        // DISEÑO HORIZONTAL COMPACTO CON BOTÓN BLUETOOTH INTEGRADO
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = DarkSurface,
            border = BorderStroke(
                1.dp,
                if (musicState.isPlaying) CianTech.copy(alpha = 0.55f) else DarkBorder
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Carátula seleccionable con D-Pad OK -> abre directo Spotify / YouTube Music TV sin cerrar Kynectia TV
                    var isHorizArtFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = {
                            if (!TvMusicControlManager.openActiveMusicAppWithoutClosing(context)) {
                                showFullMusicDialog = true
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isFromPhone) Color(0x2E2563EB) else KynectiaLime.copy(alpha = 0.18f),
                        border = BorderStroke(
                            width = if (isHorizArtFocused) 2.5.dp else 1.dp,
                            color = if (isHorizArtFocused) Color.White else CianTech.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .size(38.dp)
                            .onFocusChanged { isHorizArtFocused = it.isFocused }
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                musicState.artwork != null -> Image(
                                    bitmap = musicState.artwork!!.asImageBitmap(),
                                    contentDescription = "Abrir app de música ($titleText)",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                !musicState.artworkUrl.isNullOrBlank() -> AsyncImage(
                                    model = musicState.artworkUrl,
                                    contentDescription = "Abrir app de música ($titleText)",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                else -> Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = "Abrir app de música",
                                    tint = CianTech,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(2.dp)
                                    .size(13.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isHorizArtFocused) KynectiaBlue else Color(0xCC08142C)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    tint = if (isHorizArtFocused) Color.White else CianTech,
                                    modifier = Modifier.size(8.dp)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = titleText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isUsingSpotifyApi) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = SpotifyGreen.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.7f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SpeakerGroup,
                                            contentDescription = null,
                                            tint = SpotifyGreen,
                                            modifier = Modifier.size(9.dp)
                                        )
                                        Text(
                                            text = "API SPOTIFY",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            color = SpotifyGreen
                                        )
                                    }
                                }
                            } else if (musicState.isPlaying || !musicState.title.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isFromPhone) Color(0x2E2563EB) else Color(0x2EF59E0B)
                                ) {
                                    Text(
                                        text = if (isFromPhone) "CELULAR" else "TV",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (isFromPhone) CianTech else KynectiaOrange,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (!btState.statusMessage.isNullOrBlank() || btState.connectedDeviceName != null) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = SuccessGreen.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = btState.statusMessage ?: "BT: ${btState.connectedDeviceName}",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SuccessGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                            .widthIn(max = 180.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = subtitleText,
                            fontSize = 10.sp,
                            color = if (musicState.isPlaying) CianTech else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipPrevious,
                        label = "Ant.",
                        compact = true,
                        onClick = { TvMusicControlManager.skipPrevious(context) }
                    )
                    TvRemoteActionButton(
                        icon = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        label = if (musicState.isPlaying) "Pausa" else "Play",
                        isPrimary = true,
                        compact = true,
                        onClick = { TvMusicControlManager.togglePlayPause(context) }
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipNext,
                        label = "Sig.",
                        compact = true,
                        onClick = { TvMusicControlManager.skipNext(context) }
                    )
                    TvBluetoothHoldButton(
                        isConnected = btState.connectedDeviceName != null,
                        isConnecting = btState.isConnecting,
                        label = "BT",
                        compact = true,
                        onClick = handleBluetoothShortPress,
                        onLongClick = handleBluetoothLongPress
                    )
                    if (allowSpotifyApi && musicState.isSpotifyApiConnected) {
                        TvRemoteActionButton(
                            icon = Icons.Default.SpeakerGroup,
                            label = "Parlante",
                            contentColor = SpotifyGreen,
                            compact = true,
                            onClick = { showSpeakerPickerDialog = true }
                        )
                    }
                    TvRemoteActionButton(
                        icon = Icons.Default.LibraryMusic,
                        label = "Apps",
                        contentColor = CianTech,
                        compact = true,
                        onClick = { showFullMusicDialog = true }
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.RecordVoiceOver,
                        label = "Alexa",
                        contentColor = AlexaAccentCyan,
                        compact = true,
                        onClick = { showAlexaDialog = true }
                    )
                }
            }
        }
    }

    if (showAlexaDialog) {
        TvAlexaCommandsDialog(onDismiss = { showAlexaDialog = false })
    }

    if (showFullMusicDialog) {
        TvExpandedMusicDialog(
            onDismiss = { showFullMusicDialog = false },
            onOpenBluetooth = {
                showFullMusicDialog = false
                showBluetoothDialog = true
            },
            onOpenSpotifySpeakers = {
                showFullMusicDialog = false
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
}

/**
 * Botón D-Pad con soporte real de pulsación corta (conectar predeterminado) y
 * pulsación prolongada (mantener pulsado OK >= 550ms o toque largo -> abrir gestión Bluetooth).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvBluetoothHoldButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    label: String,
    compact: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var longPressTriggered by remember { mutableStateOf(false) }

    val accentColor = when {
        isConnected -> SuccessGreen
        isConnecting -> KynectiaOrange
        else -> CianTech
    }

    Surface(
        shape = RoundedCornerShape(if (compact) 9.dp else 11.dp),
        color = when {
            isFocused -> KynectiaBlue
            isConnected -> SuccessGreen.copy(alpha = 0.16f)
            else -> DarkSurfaceVariant
        },
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) Color.White else accentColor.copy(alpha = 0.6f)
        ),
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                val isSelectKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    code == AndroidKeyEvent.KEYCODE_ENTER ||
                    code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isSelectKey) return@onPreviewKeyEvent false

                when (keyEvent.nativeKeyEvent.action) {
                    AndroidKeyEvent.ACTION_DOWN -> {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            longPressTriggered = false
                            holdJob?.cancel()
                            holdJob = coroutineScope.launch {
                                delay(550)
                                longPressTriggered = true
                                onLongClick()
                            }
                        } else if (keyEvent.nativeKeyEvent.isLongPress && !longPressTriggered) {
                            holdJob?.cancel()
                            longPressTriggered = true
                            onLongClick()
                        }
                        true
                    }
                    AndroidKeyEvent.ACTION_UP -> {
                        holdJob?.cancel()
                        holdJob = null
                        if (!longPressTriggered) {
                            onClick()
                        }
                        longPressTriggered = false
                        true
                    }
                    else -> false
                }
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 6.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = if (isFocused) Color.White else accentColor
                )
            } else {
                Icon(
                    imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                    contentDescription = "Bluetooth",
                    tint = if (isFocused) Color.White else accentColor,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
            if (label.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) Color.White else accentColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun TvExpandedMusicDialog(
    onDismiss: () -> Unit,
    onOpenBluetooth: (() -> Unit)? = null,
    onOpenSpotifySpeakers: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val orientation = LocalTvOrientation.current
    val isVertical = orientation.isVerticalLayout
    val musicState by TvMusicControlManager.state.collectAsState()
    val btState by TvBluetoothAudioManager.state.collectAsState()
    val controlTarget by TvMusicControlManager.controlTarget.collectAsState()
    val subscription by TvTrainingRepository.userSubscription.collectAsState()
    val isLocalOnly by TvTrainingRepository.isLocalOnlyMode.collectAsState()
    val allowSpotifyApi = isLocalOnly || subscription.features.allowSpotifyIntegration
    val isPaired = remember { TvSessionStorage.getSession()?.isPaired == true && !isLocalOnly }
    val isOnline = remember { !isLocalOnly }
    val musicApps = remember { TvMusicControlManager.getMusicApps(context) }
    val playFocusRequester = remember { FocusRequester() }
    var showLocalBluetooth by remember { mutableStateOf(false) }
    var showLocalSpeakers by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        TvMusicControlManager.refreshState(context)
        TvBluetoothAudioManager.refreshState(context)
        delay(120)
        try { playFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, CianTech.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.62f)
                .widthIn(max = 620.dp)
                .heightIn(max = if (isVertical) 780.dp else 580.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(if (isVertical) 16.dp else 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isVertical) 50.dp else 58.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(KynectiaLime.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                musicState.artwork != null -> Image(
                                    bitmap = musicState.artwork!!.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                !musicState.artworkUrl.isNullOrBlank() -> AsyncImage(
                                    model = musicState.artworkUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                else -> Icon(Icons.Default.MusicNote, contentDescription = null, tint = CianTech, modifier = Modifier.size(26.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = musicState.title ?: "Control Musical Universal",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (allowSpotifyApi && (musicState.isSpotifyConnectActive || controlTarget == TvMusicControlTarget.SPOTIFY_API)) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SpotifyGreen.copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.75f))
                                    ) {
                                        Text(
                                            text = "API SPOTIFY",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            color = SpotifyGreen,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = buildString {
                                    when {
                                        musicState.isSpotifyConnectActive -> {
                                            append("API Spotify")
                                            musicState.spotifyDeviceName?.takeIf { it.isNotBlank() }?.let {
                                                append(" · $it")
                                            }
                                            append(" • ")
                                        }
                                        musicState.activeOrigin == "mobile" -> append("Desde Celular • ")
                                        else -> append("En Android TV • ")
                                    }
                                    append(musicState.artist ?: musicState.sourceAppName ?: "Spotify / YouTube Music / Apple Music")
                                },
                                fontSize = 11.sp,
                                color = if (musicState.isSpotifyConnectActive) SpotifyGreen else CianTech,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TvRemoteActionButton(
                        icon = Icons.Default.Close,
                        label = if (isVertical) "" else "Cerrar",
                        compact = isVertical,
                        onClick = onDismiss
                    )
                }

                // Selector de modo de reproducción (Auto / Esta TV / Celular / API Spotify)
                if (isOnline) {
                    val availableTargets = buildList {
                        add(TvMusicControlTarget.AUTO)
                        add(TvMusicControlTarget.TV)
                        if (isPaired) add(TvMusicControlTarget.MOBILE)
                        if (allowSpotifyApi) add(TvMusicControlTarget.SPOTIFY_API)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "MODO DE REPRODUCCIÓN / CONTROL",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = TextMuted,
                            letterSpacing = 0.8.sp
                        )
                        val rows = if (isVertical) availableTargets.chunked(2) else listOf(availableTargets)
                        rows.forEach { rowTargets ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTargets.forEach { target ->
                                    val selected = controlTarget == target
                                    TvRemoteActionButton(
                                        icon = when (target) {
                                            TvMusicControlTarget.AUTO -> Icons.Default.Sync
                                            TvMusicControlTarget.TV -> Icons.Default.Tv
                                            TvMusicControlTarget.MOBILE -> Icons.Default.Smartphone
                                            TvMusicControlTarget.SPOTIFY_API -> Icons.Default.SpeakerGroup
                                        },
                                        label = target.label,
                                        isPrimary = selected,
                                        contentColor = if (target == TvMusicControlTarget.SPOTIFY_API && !selected) SpotifyGreen else TextPrimary,
                                        compact = true,
                                        onClick = {
                                            TvMusicControlManager.setControlTarget(target)
                                            TvMusicControlManager.refreshState(context)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (isVertical && rowTargets.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Acceso directo al selector de parlantes Spotify Connect (solo desarrolladores)
                    if (allowSpotifyApi && (musicState.isSpotifyApiConnected || controlTarget == TvMusicControlTarget.SPOTIFY_API)) {
                        val speakerLabel = musicState.spotifyDeviceName?.takeIf { it.isNotBlank() }
                            ?.let { "Cambiar parlante Spotify ($it)" }
                            ?: "Cambiar parlante Spotify Connect"
                        TvRemoteActionButton(
                            icon = Icons.Default.SpeakerGroup,
                            label = speakerLabel,
                            contentColor = SpotifyGreen,
                            compact = true,
                            onClick = {
                                if (onOpenSpotifySpeakers != null) onOpenSpotifySpeakers()
                                else showLocalSpeakers = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Controles principales de reproducción
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipPrevious,
                        label = if (isVertical) "Ant." else "Anterior",
                        compact = isVertical,
                        onClick = { TvMusicControlManager.skipPrevious(context) },
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        label = if (musicState.isPlaying) "Pausar" else "Reproducir",
                        isPrimary = true,
                        compact = isVertical,
                        onClick = { TvMusicControlManager.togglePlayPause(context) },
                        modifier = Modifier
                            .weight(1.25f)
                            .focusRequester(playFocusRequester)
                    )
                    TvRemoteActionButton(
                        icon = Icons.Default.SkipNext,
                        label = if (isVertical) "Sig." else "Siguiente",
                        compact = isVertical,
                        onClick = { TvMusicControlManager.skipNext(context) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Volumen rápido + Gestión de Audio Bluetooth
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.VolumeDown,
                        label = "Bajar Vol.",
                        compact = isVertical,
                        onClick = { TvMusicControlManager.adjustVolume(context, raise = false) },
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        label = "Subir Vol.",
                        compact = isVertical,
                        onClick = { TvMusicControlManager.adjustVolume(context, raise = true) },
                        modifier = Modifier.weight(1f)
                    )
                    TvRemoteActionButton(
                        icon = if (btState.connectedDeviceName != null) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                        label = "Bluetooth",
                        contentColor = if (btState.connectedDeviceName != null) SuccessGreen else CianTech,
                        compact = isVertical,
                        onClick = {
                            if (onOpenBluetooth != null) onOpenBluetooth() else showLocalBluetooth = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Aviso si falta permiso de lectura de notificaciones/carátulas en la TV
                if (!musicState.hasNotificationAccess) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x22F59E0B),
                        border = BorderStroke(1.dp, KynectiaOrange.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Activa 'Acceso a notificaciones' para Kynectia TV para leer canción, carátula y controlar Spotify / YouTube Music de la TV.",
                                fontSize = 11.sp,
                                color = TextPrimary,
                                lineHeight = 15.sp
                            )
                            TvRemoteActionButton(
                                icon = Icons.Default.Settings,
                                label = "Abrir permisos en TV",
                                compact = true,
                                contentColor = KynectiaOrange,
                                onClick = { TvMusicControlManager.openNotificationAccessSettings(context) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                val installedApps = musicApps.filter { it.installedPackage != null }
                if (installedApps.isNotEmpty()) {
                    HorizontalDivider(color = DarkBorder)
                    Text(
                        text = "ABRIR APP DE MÚSICA EN ESTA TV",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = TextMuted,
                        letterSpacing = 0.8.sp
                    )
                    val chunkSize = if (isVertical) 2 else 3
                    installedApps.chunked(chunkSize).forEach { rowApps ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowApps.forEach { app ->
                                TvRemoteActionButton(
                                    icon = Icons.Default.LibraryMusic,
                                    label = app.displayName,
                                    onClick = {
                                        TvMusicControlManager.setControlTarget(TvMusicControlTarget.TV)
                                        TvMusicControlManager.launchApp(context, app)
                                        onDismiss()
                                    },
                                    compact = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowApps.size < chunkSize) {
                                repeat(chunkSize - rowApps.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLocalBluetooth) {
        TvBluetoothAudioDialog(onDismiss = { showLocalBluetooth = false })
    }

    if (showLocalSpeakers) {
        TvSpotifySpeakerPickerDialog(onDismiss = { showLocalSpeakers = false })
    }
}

/**
 * Selector de parlantes Spotify Connect optimizado para navegación con control remoto D-Pad
 * y orientación Horizontal / Vertical.
 */
@Composable
fun TvSpotifySpeakerPickerDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val orientation = LocalTvOrientation.current
    val isVertical = orientation.isVerticalLayout
    val devices by TvMusicControlManager.spotifyDevices.collectAsState()
    val isLoading by TvMusicControlManager.isLoadingSpotifyDevices.collectAsState()
    val statusMsg by TvMusicControlManager.spotifyStatusMessage.collectAsState()
    val musicState by TvMusicControlManager.state.collectAsState()
    val firstFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        TvMusicControlManager.clearSpotifyStatusMessage()
        TvMusicControlManager.refreshSpotifyDevices()
        delay(180)
        try { firstFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    TvOrientedDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DarkSurface,
            border = BorderStroke(1.5.dp, SpotifyGreen.copy(alpha = 0.75f)),
            modifier = Modifier
                .fillMaxWidth(if (isVertical) 0.94f else 0.58f)
                .widthIn(max = 580.dp)
                .heightIn(max = if (isVertical) 780.dp else 560.dp)
        ) {
            Column(
                modifier = Modifier.padding(if (isVertical) 16.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SpotifyGreen.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SpeakerGroup,
                                contentDescription = null,
                                tint = SpotifyGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Parlantes Spotify Connect",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = musicState.spotifyDeviceName?.let { "Activo: $it" }
                                    ?: "Elige dónde reproducir tu música",
                                fontSize = 11.sp,
                                color = SpotifyGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TvRemoteActionButton(
                            icon = Icons.Default.Refresh,
                            label = if (isVertical) "" else "Actualizar",
                            compact = true,
                            contentColor = SpotifyGreen,
                            onClick = { TvMusicControlManager.refreshSpotifyDevices() },
                            modifier = Modifier.focusRequester(firstFocusRequester)
                        )
                        TvRemoteActionButton(
                            icon = Icons.Default.Close,
                            label = if (isVertical) "" else "Cerrar",
                            compact = true,
                            onClick = onDismiss
                        )
                    }
                }

                if (!statusMsg.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SpotifyGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = statusMsg!!,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SpotifyGreen,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                if (isLoading && devices.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = SpotifyGreen
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Buscando parlantes Spotify Connect...",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                } else if (devices.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkSurfaceVariant,
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Text(
                            text = "No se encontraron dispositivos activos en tu cuenta de Spotify. Abre Spotify en un parlante, Alexa o TV y pulsa Actualizar.",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val sorted = devices.sortedByDescending { it.isActive }
                        sorted.forEach { device ->
                            TvSpotifyDeviceRow(
                                device = device,
                                onSelect = {
                                    TvMusicControlManager.transferSpotifyDevice(context, device)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSpotifyDeviceRow(
    device: SpotifyDeviceItem,
    onSelect: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val icon = when (device.type.lowercase()) {
        "tv" -> Icons.Default.Tv
        "smartphone" -> Icons.Default.Smartphone
        "computer" -> Icons.Default.Computer
        else -> Icons.Default.Speaker
    }

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(12.dp),
        color = when {
            isFocused -> KynectiaBlue
            device.isActive -> SpotifyGreen.copy(alpha = 0.16f)
            else -> DarkSurfaceVariant
        },
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = when {
                isFocused -> Color.White
                device.isActive -> SpotifyGreen
                else -> DarkBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isFocused -> Color.White
                    device.isActive -> SpotifyGreen
                    else -> CianTech
                },
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) Color.White else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(device.type)
                        device.volumePercent?.let { append(" • Vol. $it%") }
                    },
                    fontSize = 10.sp,
                    color = if (isFocused) Color.White.copy(alpha = 0.85f) else TextSecondary,
                    maxLines = 1
                )
            }
            if (device.isActive) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isFocused) Color.White.copy(alpha = 0.22f) else SpotifyGreen.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = "ACTIVO",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isFocused) Color.White else SpotifyGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            } else if (isFocused) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = "OK",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
