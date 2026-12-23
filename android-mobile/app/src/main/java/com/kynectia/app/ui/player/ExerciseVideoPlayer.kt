package com.kynectia.app.ui.player

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kynectia.app.R
import com.kynectia.app.utils.VideoCacheProvider

/**
 * Reproductor de video de ejercicio sin parpadeo en Jetpack Compose:
 * - Usa `TextureView` (desde `view_exercise_texture_player.xml`) en lugar de `SurfaceView`
 *   para evitar parpadeos al recomponer cada segundo el cronómetro, al hacer scroll o al deslizar.
 * - Observa el ciclo de vida (ON_START / ON_RESUME / ON_PAUSE / ON_STOP) para liberar el codec
 *   al suspender o ir a segundo plano y reconstruir/reanudar limpiamente el reproductor y su textura
 *   al volver (evitando que el video quede congelado o pausado para siempre).
 * - No solicita AudioFocus para no pausar Spotify, Apple Music ni YouTube Music.
 */
@OptIn(UnstableApi::class)
@Composable
fun ExerciseVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isForeground by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var resumeTrigger by remember { mutableStateOf(0) }
    var lastPositionMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var lastUrl by remember { mutableStateOf(videoUrl) }

    val exoPlayer = remember(isForeground) {
        if (!isForeground) {
            null
        } else {
            val smoothLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 2500,
                    /* maxBufferMs = */ 8000,
                    /* bufferForPlaybackMs = */ 200,
                    /* bufferForPlaybackAfterRebufferMs = */ 400
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            ExoPlayer.Builder(context.applicationContext)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        VideoCacheProvider.getCacheDataSourceFactory(context.applicationContext)
                    )
                )
                .setLoadControl(smoothLoadControl)
                .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
                .setHandleAudioBecomingNoisy(false)
                .build().apply {
                    // Desactivar pista de audio y subtítulos para no decodificar audio innecesario en CPU y eliminar micro-tirones
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    repeatMode = Player.REPEAT_MODE_ALL
                    volume = 0f
                    playWhenReady = true
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            android.util.Log.e("ExerciseVideoPlayer", "❌ Error reproduciendo video: ${error.message}", error)
                            // Reintento único automático si el error ocurrió al despertar de suspensión
                            try {
                                val uri = currentMediaItem?.localConfiguration?.uri
                                if (uri != null && isForeground) {
                                    prepare()
                                    playWhenReady = true
                                }
                            } catch (_: Exception) {}
                        }
                    })
                }
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    isForeground = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    isForeground = true
                    resumeTrigger++
                    exoPlayer?.let { p ->
                        if (p.playbackState == Player.STATE_IDLE ||
                            p.playbackState == Player.STATE_ENDED ||
                            p.playerError != null
                        ) {
                            p.prepare()
                        }
                        p.playWhenReady = true
                        p.play()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    exoPlayer?.let { p ->
                        if (p.currentPosition > 0L) {
                            lastPositionMs = p.currentPosition
                        }
                        p.pause()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    exoPlayer?.let { p ->
                        if (p.currentPosition > 0L) {
                            lastPositionMs = p.currentPosition
                        }
                    }
                    isForeground = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(exoPlayer, videoUrl, resumeTrigger) {
        val player = exoPlayer ?: return@LaunchedEffect
        val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val urlChanged = currentUri != videoUrl
        if (urlChanged) {
            val savedPos = if (lastUrl == videoUrl && lastPositionMs > 0L) lastPositionMs else 0L
            lastUrl = videoUrl
            player.setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
            player.prepare()
            if (savedPos > 0L) {
                player.seekTo(savedPos)
            }
        } else if (player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED ||
            player.playerError != null
        ) {
            player.prepare()
        }
        player.playWhenReady = true
        player.play()
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer?.let { p ->
                    if (p.currentPosition > 0L) {
                        lastPositionMs = p.currentPosition
                    }
                    p.stop()
                    p.clearMediaItems()
                    p.release()
                }
            } catch (e: Exception) {
                android.util.Log.w("ExerciseVideoPlayer", "Error liberando player: ${e.message}")
            }
        }
    }

    Box(
        modifier = modifier
            .then(if (cornerRadius > 0.dp) Modifier.clip(RoundedCornerShape(cornerRadius)) else Modifier)
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (exoPlayer != null) {
            key(exoPlayer) {
                AndroidView(
                    factory = { ctx ->
                        val view = LayoutInflater.from(ctx).inflate(
                            R.layout.view_exercise_texture_player,
                            null,
                            false
                        ) as PlayerView
                        view.apply {
                            player = exoPlayer
                            useController = false
                            this.resizeMode = resizeMode
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setKeepContentOnPlayerReset(true)
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { playerView ->
                        if (playerView.player !== exoPlayer) {
                            playerView.player = exoPlayer
                        }
                        if (playerView.resizeMode != resizeMode) {
                            playerView.resizeMode = resizeMode
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        // Capa transparente superpuesta para permitir que los gestos de Compose (swipe horizontal) fluyan sin bloqueo
        Box(modifier = Modifier.fillMaxSize())
    }
}
