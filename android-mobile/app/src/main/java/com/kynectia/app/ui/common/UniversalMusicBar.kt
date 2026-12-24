package com.kynectia.app.ui.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.model.SpotifyDeviceItem
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.music.BluetoothAudioManager
import com.kynectia.app.music.MusicControlManager
import com.kynectia.app.music.MusicControlTarget
import com.kynectia.app.theme.*
import kotlinx.coroutines.delay

private val SpotifyGreen = Color(0xFF1DB954)

/**
 * Barra universal de música siempre visible (Spotify, Apple Music, YouTube Music, etc.).
 * Muestra carátula, título, artista y dispositivo de origen (Celular o TV) sincronizados
 * en tiempo real sin importar dónde esté sonando la música.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UniversalMusicBar(
    modifier: Modifier = Modifier,
    docked: Boolean = false,
    glassStyle: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val musicState by MusicControlManager.state.collectAsState()
    val controlTarget by MusicControlManager.controlTarget.collectAsState()
    val btState by BluetoothAudioManager.state.collectAsState()
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
    val isDeveloper by TrainingRepository.isDeveloperAccount.collectAsState()
    val subscription by TrainingRepository.userSubscription.collectAsState()
    if (!subscription.features.allowMusicPlayer) {
        return
    }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showSpeakerPickerDialog by remember { mutableStateOf(false) }
    var showAlexaDialog by remember { mutableStateOf(false) }

    val allowSpotifyApi = isDeveloper && subscription.features.allowSpotifyIntegration
    val isUsingSpotifyApi = allowSpotifyApi && (musicState.isSpotifyConnectActive ||
        (controlTarget == MusicControlTarget.SPOTIFY_API && musicState.isSpotifyApiConnected))

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        BluetoothAudioManager.refreshState(context)
        if (BluetoothAudioManager.hasPermissions(context)) {
            if (!BluetoothAudioManager.forceConnectDefault(context)) {
                showBluetoothDialog = true
            }
        }
    }

    LaunchedEffect(Unit) {
        BluetoothAudioManager.refreshState(context)
        while (true) {
            MusicControlManager.refreshState(context, publishToRemote = TvCastManager.isTvConnected.value)
            BluetoothAudioManager.refreshState(context)
            delay(2000)
        }
    }

    val handleBluetoothShortTap: () -> Unit = {
        if (!BluetoothAudioManager.hasPermissions(context)) {
            btPermissionLauncher.launch(BluetoothAudioManager.requiredPermissions())
        } else {
            val handled = BluetoothAudioManager.forceConnectDefault(context)
            if (!handled) {
                showBluetoothDialog = true
            }
        }
    }

    val handleBluetoothLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        showBluetoothDialog = true
    }

    val isRemoteTvActive = musicState.activeOrigin == "tv" && isTvConnected
    val isControllingTv = MusicControlManager.isControllingTvNow()

    val primaryTitle = when {
        !musicState.title.isNullOrBlank() -> musicState.title!!
        isControllingTv -> "Música en Android TV"
        else -> "Música de Entrenamiento"
    }
    val originTag = when {
        isRemoteTvActive || isControllingTv -> "TV"
        musicState.isPlaying || !musicState.title.isNullOrBlank() -> "Celular"
        else -> null
    }
    val subtitle = when {
        !musicState.artist.isNullOrBlank() -> {
            val appPrefix = musicState.sourceAppName?.let { "$it • " } ?: ""
            "$appPrefix${musicState.artist}"
        }
        musicState.isPlaying -> "${musicState.sourceAppName ?: "Spotify / Apple Music"} • Reproduciendo"
        isControllingTv -> "Controlando música de la pantalla TV"
        else -> "Spotify • Apple Music • YouTube Music"
    }

    val connectedDeviceLabel = when {
        isUsingSpotifyApi && !musicState.spotifyDeviceName.isNullOrBlank() -> musicState.spotifyDeviceName!!
        !btState.connectedDeviceName.isNullOrBlank() -> btState.connectedDeviceName!!
        !musicState.spotifyDeviceName.isNullOrBlank() -> musicState.spotifyDeviceName!!
        isRemoteTvActive || isControllingTv -> "Android TV"
        musicState.isPlaying || !musicState.title.isNullOrBlank() -> "Celular"
        else -> null
    }
    val connectedDeviceIcon = when {
        isUsingSpotifyApi && !musicState.spotifyDeviceName.isNullOrBlank() -> Icons.Default.Speaker
        !btState.connectedDeviceName.isNullOrBlank() -> Icons.Default.BluetoothConnected
        isRemoteTvActive || isControllingTv -> Icons.Default.Tv
        else -> Icons.Default.Smartphone
    }

    val shape = if (docked) RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp) else RoundedCornerShape(14.dp)
    val barBg = if (glassStyle) CristalGlassTile else DarkSurface
    val barBorder = if (glassStyle) {
        if (isUsingSpotifyApi) SpotifyGreen.copy(alpha = 0.65f)
        else if (musicState.isPlaying || isRemoteTvActive) CristalCyan.copy(alpha = 0.55f)
        else CristalGlassBorderSoft
    } else {
        if (isUsingSpotifyApi) SpotifyGreen.copy(alpha = 0.55f)
        else if (musicState.isPlaying || isRemoteTvActive) CianTech.copy(alpha = 0.5f)
        else DarkBorder
    }
    val primaryTextColor = if (glassStyle) CristalTextPrimary else TextPrimary
    val secondaryTextColor = if (glassStyle) CristalTextSecondary else TextSecondary
    val playBtnBg = if (glassStyle) CristalEmerald else KynectiaLime
    val playBtnTint = if (glassStyle) CristalOnEmerald else Blanco
    val deviceAccentColor = when {
        isUsingSpotifyApi -> SpotifyGreen
        !btState.connectedDeviceName.isNullOrBlank() -> if (glassStyle) CristalEmerald else SuccessGreen
        isRemoteTvActive || isControllingTv -> CalorieOrange
        else -> if (glassStyle) CristalCyan else CianTech
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = barBg,
        border = BorderStroke(1.dp, barBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (docked) 5.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // FILA 1 compacta: Carátula + Título/Dispositivo + Artista/App (sin "...")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (docked) 32.dp else 36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isRemoteTvActive) Color(0x2EF59E0B) else KynectiaLime.copy(alpha = 0.16f))
                        .clickable {
                            if (!MusicControlManager.openActiveMusicAppWithoutClosing(context)) {
                                showMusicSheet = true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        musicState.artwork != null -> {
                            Image(
                                bitmap = musicState.artwork!!.asImageBitmap(),
                                contentDescription = "Abrir app de música ($primaryTitle)",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        !musicState.artworkUrl.isNullOrBlank() -> {
                            AsyncImage(
                                model = musicState.artworkUrl,
                                contentDescription = "Abrir app de música ($primaryTitle)",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = if (isRemoteTvActive || isControllingTv) Icons.Default.Tv else Icons.Default.MusicNote,
                                contentDescription = "Abrir app de música",
                                tint = if (isRemoteTvActive || isControllingTv) CalorieOrange else CianTech,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(1.dp)
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC08142C)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(7.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showMusicSheet = true },
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = primaryTitle,
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            lineHeight = 13.sp,
                            color = primaryTextColor,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f)
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        if (connectedDeviceLabel != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = deviceAccentColor.copy(alpha = 0.14f),
                                border = BorderStroke(0.7.dp, deviceAccentColor.copy(alpha = 0.5f)),
                                modifier = Modifier.widthIn(max = 120.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = connectedDeviceIcon,
                                        contentDescription = null,
                                        tint = deviceAccentColor,
                                        modifier = Modifier.size(9.5.dp)
                                    )
                                    Text(
                                        text = connectedDeviceLabel,
                                        color = deviceAccentColor,
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                                    )
                                }
                            }
                        }
                        if (isUsingSpotifyApi) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SpotifyGreen.copy(alpha = 0.18f),
                                border = BorderStroke(0.7.dp, SpotifyGreen.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "API",
                                    color = SpotifyGreen,
                                    fontSize = 7.5.sp,
                                    lineHeight = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = btState.statusMessage ?: subtitle,
                        fontSize = 10.sp,
                        lineHeight = 11.5.sp,
                        color = when {
                            !btState.statusMessage.isNullOrBlank() -> if (glassStyle) CristalEmerald else SuccessGreen
                            musicState.isPlaying -> if (glassStyle) CristalCyan else CianTech
                            else -> secondaryTextColor
                        },
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }

            // FILA 2 compacta: Controles de reproducción + Bluetooth + Parlante Spotify + Apps + Alexa
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { MusicControlManager.skipPrevious(context) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Canción anterior",
                            tint = primaryTextColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(
                        onClick = { MusicControlManager.togglePlayPause(context) },
                        shape = CircleShape,
                        color = playBtnBg,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Reproducir o pausar música",
                                tint = playBtnTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { MusicControlManager.skipNext(context) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Siguiente canción",
                            tint = primaryTextColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val btConnected = btState.connectedDeviceName != null
                    Surface(
                        shape = CircleShape,
                        color = when {
                            btConnected -> SuccessGreen.copy(alpha = 0.18f)
                            btState.isConnecting -> CalorieOrange.copy(alpha = 0.18f)
                            else -> CianTech.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                btConnected -> SuccessGreen.copy(alpha = 0.65f)
                                btState.isConnecting -> CalorieOrange.copy(alpha = 0.65f)
                                else -> CianTech.copy(alpha = 0.4f)
                            }
                        ),
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = handleBluetoothShortTap,
                                onLongClick = handleBluetoothLongPress
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (btState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp,
                                    color = CalorieOrange
                                )
                            } else {
                                Icon(
                                    imageVector = if (btConnected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                                    contentDescription = "Audio Bluetooth (mantener para configurar)",
                                    tint = if (btConnected) SuccessGreen else CianTech,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    if (isDeveloper && musicState.isSpotifyApiConnected) {
                        Surface(
                            onClick = { showSpeakerPickerDialog = true },
                            shape = CircleShape,
                            color = SpotifyGreen.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.65f)),
                            modifier = Modifier.size(27.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SpeakerGroup,
                                    contentDescription = "Cambiar parlante Spotify",
                                    tint = SpotifyGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { showMusicSheet = true },
                        shape = RoundedCornerShape(999.dp),
                        color = CianTech.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CianTech.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LibraryMusic,
                                contentDescription = "Elegir app o modo de música",
                                tint = CianTech,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Apps",
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = CianTech,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        onClick = { showAlexaDialog = true },
                        shape = CircleShape,
                        color = Color(0xFF00CAFF).copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color(0xFF00CAFF).copy(alpha = 0.7f)),
                        modifier = Modifier.size(27.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = "Comandos de voz Alexa",
                                tint = Color(0xFF00CAFF),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAlexaDialog) {
        AlexaCommandsDialog(onDismiss = { showAlexaDialog = false })
    }

    if (showBluetoothDialog) {
        MobileBluetoothAudioDialog(onDismiss = { showBluetoothDialog = false })
    }

    if (showSpeakerPickerDialog) {
        MobileSpotifySpeakerPickerDialog(onDismiss = { showSpeakerPickerDialog = false })
    }

    if (showMusicSheet) {
        val musicApps = remember { MusicControlManager.getMusicApps(context) }

        AlertDialog(
            onDismissRequest = { showMusicSheet = false },
            containerColor = DarkSurface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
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
                            else -> Icon(Icons.Default.MusicNote, contentDescription = null, tint = CianTech)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = musicState.title ?: "Control Musical Universal",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isUsingSpotifyApi) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = SpotifyGreen.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.7f))
                                ) {
                                    Text(
                                        text = "API SPOTIFY",
                                        color = SpotifyGreen,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = subtitle,
                            color = if (isUsingSpotifyApi) SpotifyGreen else TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Selector de modo de reproducción (Auto / Celular / TV / API Spotify)
                    Text(
                        text = "MODO DE REPRODUCCIÓN / CONTROL",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = TextMuted
                    )
                    val targets = buildList {
                        add(MusicControlTarget.AUTO)
                        add(MusicControlTarget.MOBILE)
                        if (isTvConnected) add(MusicControlTarget.TV)
                        if (isDeveloper) add(MusicControlTarget.SPOTIFY_API)
                    }
                    targets.chunked(2).forEach { rowTargets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowTargets.forEach { target ->
                                val selected = controlTarget == target
                                val isSpotifyTarget = target == MusicControlTarget.SPOTIFY_API
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        MusicControlManager.setControlTarget(context, target)
                                        MusicControlManager.refreshState(context, publishToRemote = isTvConnected)
                                    },
                                    label = {
                                        Text(
                                            text = target.label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = if (isSpotifyTarget) SpotifyGreen else KynectiaLime,
                                        selectedLabelColor = Blanco,
                                        containerColor = DarkSurfaceVariant,
                                        labelColor = if (isSpotifyTarget) SpotifyGreen else TextSecondary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowTargets.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    // Acceso directo al selector de parlantes Spotify Connect (solo desarrolladores)
                    if (isDeveloper && (musicState.isSpotifyApiConnected || controlTarget == MusicControlTarget.SPOTIFY_API)) {
                        Surface(
                            onClick = {
                                showMusicSheet = false
                                showSpeakerPickerDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = SpotifyGreen.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SpeakerGroup,
                                        contentDescription = null,
                                        tint = SpotifyGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Parlantes Spotify Connect",
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = musicState.spotifyDeviceName?.let { "Activo: $it" }
                                                ?: "Elegir parlante (Echo, TV, PC, etc.)",
                                            color = SpotifyGreen,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "Cambiar",
                                    color = SpotifyGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { MusicControlManager.adjustVolume(context, raise = false) },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Vol -", color = TextPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { MusicControlManager.adjustVolume(context, raise = true) },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Vol +", color = TextPrimary, fontSize = 12.sp)
                        }
                    }

                    // Acceso directo al gestor de audio Bluetooth
                    Surface(
                        onClick = {
                            showMusicSheet = false
                            showBluetoothDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (btState.connectedDeviceName != null) SuccessGreen.copy(alpha = 0.14f) else DarkSurfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (btState.connectedDeviceName != null) SuccessGreen.copy(alpha = 0.55f) else CianTech.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (btState.connectedDeviceName != null) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth,
                                    contentDescription = null,
                                    tint = if (btState.connectedDeviceName != null) SuccessGreen else CianTech,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Audio Bluetooth",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = btState.connectedDeviceName
                                            ?: btState.defaultDeviceName?.let { "Predet.: $it" }
                                            ?: "Escanear, vincular y elegir predeterminado",
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = "Gestionar",
                                color = CianTech,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider(color = DarkBorder)

                    Text(
                        text = "Abrir tu plataforma de música favorita:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = CianTech
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        musicApps.take(5).forEach { app ->
                            Surface(
                                onClick = {
                                    MusicControlManager.launchMusicApp(context, app)
                                    showMusicSheet = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = DarkSurfaceVariant,
                                border = BorderStroke(1.dp, if (app.isInstalled) CianTech.copy(alpha = 0.45f) else DarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = app.displayName,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = if (app.isInstalled) "Abrir" else "Instalar / Web",
                                        color = if (app.isInstalled) SuccessGreen else TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (!musicState.hasNotificationAccess) {
                        HorizontalDivider(color = DarkBorder)
                        Surface(
                            onClick = { MusicControlManager.openNotificationAccessSettings(context) },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x1F2563EB),
                            border = BorderStroke(1.dp, CianTech.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = CianTech, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Activa acceso a notificaciones para leer carátula, título y artista en vivo de Spotify / Apple Music.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showMusicSheet = false },
                    colors = ButtonDefaults.buttonColors(containerColor = KynectiaLime, contentColor = Blanco)
                ) {
                    Text("Listo", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun MobileSpotifySpeakerPickerDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val devices by MusicControlManager.spotifyDevices.collectAsState()
    val isLoading by MusicControlManager.isLoadingSpotifyDevices.collectAsState()
    val statusMsg by MusicControlManager.spotifyStatusMessage.collectAsState()
    val musicState by MusicControlManager.state.collectAsState()

    LaunchedEffect(Unit) {
        MusicControlManager.clearSpotifyStatusMessage()
        MusicControlManager.refreshSpotifyDevices(context)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SpotifyGreen.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.SpeakerGroup, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Parlantes Spotify Connect",
                        fontFamily = Exo2,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary,
                        fontSize = 15.sp
                    )
                    Text(
                        text = musicState.spotifyDeviceName?.let { "Activo: $it" } ?: "Elige dónde reproducir",
                        color = SpotifyGreen,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { MusicControlManager.refreshSpotifyDevices(context) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!statusMsg.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SpotifyGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = statusMsg!!,
                            color = SpotifyGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                if (isLoading && devices.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Buscando parlantes Spotify...", color = TextSecondary, fontSize = 12.sp)
                    }
                } else if (devices.isEmpty()) {
                    Text(
                        text = "No se encontraron dispositivos Spotify Connect activos. Abre Spotify en tu parlante, Echo o TV y pulsa Actualizar.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    devices.sortedByDescending { it.isActive }.forEach { device: SpotifyDeviceItem ->
                        val icon = when (device.type.lowercase()) {
                            "tv" -> Icons.Default.Tv
                            "smartphone" -> Icons.Default.Smartphone
                            "computer" -> Icons.Default.Computer
                            else -> Icons.Default.Speaker
                        }
                        Surface(
                            onClick = { MusicControlManager.transferSpotifyDevice(context, device) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (device.isActive) SpotifyGreen.copy(alpha = 0.16f) else DarkSurfaceVariant,
                            border = BorderStroke(1.dp, if (device.isActive) SpotifyGreen else DarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (device.isActive) SpotifyGreen else CianTech,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.name,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(device.type)
                                            device.volumePercent?.let { append(" • Vol. $it%") }
                                        },
                                        color = TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                if (device.isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SpotifyGreen.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            text = "ACTIVO",
                                            color = SpotifyGreen,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Blanco)
            ) {
                Text("Cerrar", fontWeight = FontWeight.Bold)
            }
        }
    )
}
