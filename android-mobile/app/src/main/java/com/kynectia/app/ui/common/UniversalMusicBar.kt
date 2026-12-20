package com.kynectia.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.music.MusicControlManager
import com.kynectia.app.theme.*
import kotlinx.coroutines.delay

/**
 * Barra universal de música siempre visible (Spotify, Apple Music, YouTube Music, etc.).
 * Muestra carátula, título, artista y dispositivo de origen (Celular o TV) sincronizados
 * en tiempo real sin importar dónde esté sonando la música.
 */
@Composable
fun UniversalMusicBar(
    modifier: Modifier = Modifier,
    docked: Boolean = false
) {
    val context = LocalContext.current
    val musicState by MusicControlManager.state.collectAsState()
    val isTvConnected by TvCastManager.isTvConnected.collectAsState()
    var showMusicSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            MusicControlManager.refreshState(context, publishToRemote = TvCastManager.isTvConnected.value)
            delay(2000)
        }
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

    val shape = if (docked) RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp) else RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = DarkSurface,
        border = BorderStroke(
            1.dp,
            if (musicState.isPlaying || isRemoteTvActive) CianTech.copy(alpha = 0.5f) else DarkBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (docked) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Carátula de la canción + título + artista + badge Celular/TV
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showMusicSheet = true }
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (docked) 38.dp else 42.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isRemoteTvActive) Color(0x2EF59E0B) else KynectiaLime.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        musicState.artwork != null -> {
                            Image(
                                bitmap = musicState.artwork!!.asImageBitmap(),
                                contentDescription = primaryTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        !musicState.artworkUrl.isNullOrBlank() -> {
                            AsyncImage(
                                model = musicState.artworkUrl,
                                contentDescription = primaryTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = if (isRemoteTvActive || isControllingTv) Icons.Default.Tv else Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = if (isRemoteTvActive || isControllingTv) CalorieOrange else CianTech,
                                modifier = Modifier.size(20.dp)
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
                            text = primaryTitle,
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (originTag != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (originTag == "TV") Color(0x2EF59E0B) else Color(0x2E2563EB)
                            ) {
                                Text(
                                    text = originTag,
                                    color = if (originTag == "TV") CalorieOrange else CianTech,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        color = if (musicState.isPlaying) CianTech else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Controles multimedia universales: Anterior, Play/Pausa, Siguiente, Apps
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { MusicControlManager.skipPrevious(context) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Canción anterior",
                        tint = TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Surface(
                    onClick = { MusicControlManager.togglePlayPause(context) },
                    shape = CircleShape,
                    color = KynectiaLime,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (musicState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Reproducir o pausar música",
                            tint = Blanco,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { MusicControlManager.skipNext(context) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Siguiente canción",
                        tint = TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = { showMusicSheet = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LibraryMusic,
                        contentDescription = "Elegir app de música",
                        tint = CianTech,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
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
                    Column {
                        Text(
                            text = musicState.title ?: "Control Musical Universal",
                            fontFamily = Exo2,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Selector de destino cuando hay TV vinculada (Automático / Teléfono / Pantalla TV)
                    if (isTvConnected) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = musicState.manualTargetTv == null,
                                onClick = { MusicControlManager.setControlTvTarget(null) },
                                label = { Text("Auto", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = KynectiaLime,
                                    selectedLabelColor = Blanco,
                                    containerColor = DarkSurfaceVariant,
                                    labelColor = TextSecondary
                                ),
                                modifier = Modifier.weight(0.8f)
                            )
                            FilterChip(
                                selected = musicState.manualTargetTv == false,
                                onClick = { MusicControlManager.setControlTvTarget(false) },
                                label = { Text("Celular", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = KynectiaLime,
                                    selectedLabelColor = Blanco,
                                    containerColor = DarkSurfaceVariant,
                                    labelColor = TextSecondary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = musicState.manualTargetTv == true,
                                onClick = { MusicControlManager.setControlTvTarget(true) },
                                label = { Text("TV", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = KynectiaLime,
                                    selectedLabelColor = Blanco,
                                    containerColor = DarkSurfaceVariant,
                                    labelColor = TextSecondary
                                ),
                                modifier = Modifier.weight(0.8f)
                            )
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
