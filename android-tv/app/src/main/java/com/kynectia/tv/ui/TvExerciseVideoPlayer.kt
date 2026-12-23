package com.kynectia.tv.ui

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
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
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kynectia.tv.R
import com.kynectia.tv.ui.common.LocalTvOrientation
import com.kynectia.tv.utils.TvVideoCacheProvider

/**
 * Reproductor de video de ejercicio optimizado sin lag para Android TV:
 * - Usa SurfaceView (overlay por hardware zero-copy) cuando no hay rotación gráfica (0°),
 *   y TextureView únicamente en orientaciones rotadas (90°/180°/270°).
 * - Desactiva pistas de audio y subtítulos para no instanciar decodificador AAC por CPU.
 * - Reutiliza una sola instancia de ExoPlayer y evita relayouts en cada tick del cronómetro.
 * - Libera decodificador y memoria automáticamente al ir a segundo plano (ON_STOP).
 */
@OptIn(UnstableApi::class)
@Composable
fun TvExerciseVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
    videoScale: Float = 1.0f,
    videoOffsetXFraction: Float = 0.0f,
    videoOffsetYFraction: Float = 0.0f,
    onVideoAspectRatioChanged: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val orientation = LocalTvOrientation.current
    val isTransformed = abs(videoScale - 1.0f) >= 0.005f ||
        abs(videoOffsetXFraction) >= 0.005f ||
        abs(videoOffsetYFraction) >= 0.005f
    // SurfaceView para reproducción nativa 0° sin transformación; TextureView cuando está rotado o con zoom/desplazamiento
    val useHardwareSurface = orientation.rotationDegrees == 0f && !isTransformed

    var isForeground by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isForeground = true
                Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val exoPlayer = remember(isForeground) {
        if (!isForeground) {
            null
        } else {
            val smoothLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 2500,
                    /* maxBufferMs = */ 8000,
                    /* bufferForPlaybackMs = */ 250,
                    /* bufferForPlaybackAfterRebufferMs = */ 500
                )
                .setTargetBufferBytes(8 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            ExoPlayer.Builder(context.applicationContext)
                .setLoadControl(smoothLoadControl)
                .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
                .setHandleAudioBecomingNoisy(false)
                .build().apply {
                    // Desactivar pista de audio y subtítulos: evita decodificar AAC en CPU y elimina tirones/lag
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    repeatMode = Player.REPEAT_MODE_ALL
                    videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    volume = 0f
                    playWhenReady = true
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            android.util.Log.e("TvExerciseVideoPlayer", "❌ Error reproduciendo video en TV ($videoUrl): ${error.message}", error)
                        }
                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                                if (ratio.isFinite() && ratio > 0.2f) {
                                    onVideoAspectRatioChanged?.invoke(ratio)
                                }
                            }
                        }
                    })
                }
        }
    }

    LaunchedEffect(exoPlayer, videoUrl) {
        val player = exoPlayer ?: return@LaunchedEffect
        val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        if (currentUri != videoUrl) {
            val isLocalUri = videoUrl.startsWith("file://") ||
                videoUrl.startsWith("content://") ||
                videoUrl.startsWith("android.resource://")
            val dataSourceFactory = if (isLocalUri) {
                // Los archivos ya descargados en la TV se leen directo sin duplicarlos en la caché LRU
                DefaultDataSource.Factory(context.applicationContext)
            } else {
                TvVideoCacheProvider.getCacheDataSourceFactory(context.applicationContext)
            }
            val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(Uri.parse(videoUrl)))
            player.setMediaSource(mediaSource)
            player.prepare()
            player.playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            exoPlayer?.release()
        }
    }

    Box(
        modifier = modifier
            .then(if (cornerRadius > 0.dp) Modifier.clip(RoundedCornerShape(cornerRadius)) else Modifier.clipToBounds())
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (exoPlayer != null) {
            key(useHardwareSurface) {
                val layoutRes = if (useHardwareSurface) {
                    R.layout.tv_exercise_player_view_surface
                } else {
                    R.layout.tv_exercise_player_view
                }
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(layoutRes, null) as PlayerView).apply {
                            player = exoPlayer
                            useController = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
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
                        playerView.isFocusable = false
                        playerView.isFocusableInTouchMode = false
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = false }
                        .graphicsLayer {
                            scaleX = videoScale
                            scaleY = videoScale
                            translationX = size.width * videoOffsetXFraction
                            translationY = size.height * videoOffsetYFraction
                        }
                )
            }
        }
    }
}
