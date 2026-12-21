package com.kynectia.app.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import com.kynectia.app.data.model.TvMediaNowPlayingPayload
import com.kynectia.app.data.tv.TvCastManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

data class MusicAppOption(
    val id: String,
    val displayName: String,
    val packageName: String,
    val webFallbackUrl: String,
    val isInstalled: Boolean
)

data class MusicPlaybackState(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val sourceAppName: String? = null,
    val sourcePackageName: String? = null,
    val artwork: Bitmap? = null,
    val artworkUrl: String? = null,
    val activeOrigin: String = "mobile", // "mobile" o "tv"
    val hasNotificationAccess: Boolean = false,
    val manualTargetTv: Boolean? = null // null = automático según dónde suene
)

/**
 * Controlador universal de música para Kynectia Mobile con sincronización bidireccional
 * de título, artista y carátula entre el Celular y la Pantalla Android TV.
 */
object MusicControlManager {
    private val _state = MutableStateFlow(MusicPlaybackState())
    val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    @Volatile
    private var remoteMediaState: TvMediaNowPlayingPayload? = null
    @Volatile
    private var cachedRemoteBase64Hash: Int = 0
    @Volatile
    private var cachedRemoteBitmap: Bitmap? = null

    @Volatile
    private var lastPublishedSignature: String = ""
    @Volatile
    private var lastPublishedAtMs: Long = 0L

    private val knownApps = listOf(
        Triple("spotify", "Spotify", "com.spotify.music" to "https://open.spotify.com"),
        Triple("apple_music", "Apple Music", "com.apple.android.music" to "https://music.apple.com"),
        Triple("yt_music", "YouTube Music", "com.google.android.apps.youtube.music" to "https://music.youtube.com"),
        Triple("amazon_music", "Amazon Music", "com.amazon.mp3" to "https://music.amazon.com"),
        Triple("deezer", "Deezer", "deezer.android.app" to "https://www.deezer.com"),
        Triple("tidal", "TIDAL", "com.aspiro.tidal" to "https://listen.tidal.com")
    )

    fun setControlTvTarget(targetTv: Boolean?) {
        _state.value = _state.value.copy(manualTargetTv = targetTv)
    }

    fun isControllingTvNow(): Boolean {
        if (!TvCastManager.isTvConnected.value) return false
        val s = _state.value
        return s.manualTargetTv ?: (s.activeOrigin == "tv")
    }

    fun hasNotificationListenerPermission(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val expected = ComponentName(context, KynectiaMusicListenerService::class.java).flattenToString()
            flat.contains(expected) || flat.contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun getActiveController(context: Context): MediaController? {
        if (!hasNotificationListenerPermission(context)) return null
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return null
            val component = ComponentName(context, KynectiaMusicListenerService::class.java)
            val controllers = msm.getActiveSessions(component)
                .filter { it.packageName != context.packageName }
            controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun friendlyAppName(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        knownApps.find { it.third.first == packageName }?.let { return it.second }
        return when {
            packageName.contains("spotify", ignoreCase = true) -> "Spotify"
            packageName.contains("apple", ignoreCase = true) -> "Apple Music"
            packageName.contains("youtube", ignoreCase = true) -> "YouTube Music"
            packageName.contains("amazon", ignoreCase = true) -> "Amazon Music"
            packageName.contains("deezer", ignoreCase = true) -> "Deezer"
            packageName.contains("soundcloud", ignoreCase = true) -> "SoundCloud"
            else -> "Reproductor"
        }
    }

    private fun encodeArtworkToBase64(bitmap: Bitmap?): String? {
        if (bitmap == null) return null
        return try {
            val maxDim = 160
            val w = bitmap.width
            val h = bitmap.height
            val scaled = if (w > maxDim || h > maxDim) {
                val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
                Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
            } else bitmap
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
            if (scaled !== bitmap) scaled.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadLocalUriBitmap(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeArtworkBase64(b64: String?): Bitmap? {
        if (b64.isNullOrBlank()) return null
        val hash = b64.hashCode()
        if (hash == cachedRemoteBase64Hash && cachedRemoteBitmap != null) {
            return cachedRemoteBitmap
        }
        return try {
            val clean = b64.substringAfter("base64,", b64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            cachedRemoteBase64Hash = hash
            cachedRemoteBitmap = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun applyRemoteMediaState(remote: TvMediaNowPlayingPayload) {
        remoteMediaState = remote
        val cur = _state.value
        val hasPayload = remote.isPlaying || !remote.title.isNullOrBlank()
        if (remote.origin == "tv") {
            val localPlaying = cur.activeOrigin == "mobile" && cur.isPlaying
            if (!localPlaying || remote.isPlaying) {
                _state.value = cur.copy(
                    isPlaying = remote.isPlaying,
                    title = remote.title,
                    artist = remote.artist,
                    sourceAppName = remote.sourceAppName ?: "Android TV",
                    artwork = decodeArtworkBase64(remote.artworkBase64),
                    artworkUrl = remote.artworkUrl,
                    activeOrigin = "tv"
                )
            }
        } else if (remote.origin == "mobile" && hasPayload) {
            _state.value = cur.copy(
                isPlaying = remote.isPlaying || cur.isPlaying,
                title = remote.title ?: cur.title,
                artist = remote.artist ?: cur.artist,
                sourceAppName = remote.sourceAppName ?: cur.sourceAppName ?: "Celular",
                artwork = decodeArtworkBase64(remote.artworkBase64) ?: cur.artwork,
                artworkUrl = remote.artworkUrl ?: cur.artworkUrl,
                activeOrigin = "mobile"
            )
        } else if (!hasPayload && cur.activeOrigin == remote.origin) {
            _state.value = cur.copy(
                isPlaying = false,
                title = null,
                artist = null,
                sourceAppName = null,
                artwork = null,
                artworkUrl = null
            )
        }
    }

    fun refreshState(context: Context, publishToRemote: Boolean = false) {
        val appCtx = context.applicationContext
        val hasAccess = hasNotificationListenerPermission(appCtx)
        val controller = getActiveController(appCtx)

        var localPlaying = false
        var localTitle: String? = null
        var localArtist: String? = null
        var localApp: String? = null
        var localPkg: String? = null
        var localArtwork: Bitmap? = null
        var localArtUri: String? = null

        if (controller != null) {
            val meta = controller.metadata
            val pbState = controller.playbackState
            localPkg = controller.packageName
            localTitle = (meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.takeIf { it.isNotBlank() }
            localArtist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))?.takeIf { it.isNotBlank() }
            val rawArtUri = listOf(
                meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                meta?.getString(MediaMetadata.METADATA_KEY_ART_URI),
                meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ).firstOrNull { !it.isNullOrBlank() }
            localArtUri = rawArtUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            localArtwork = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                ?: loadLocalUriBitmap(appCtx, rawArtUri)
            localApp = friendlyAppName(controller.packageName)
            localPlaying = pbState?.state == PlaybackState.STATE_PLAYING
        }

        val hasLocalRealTrack = controller != null && (localPlaying || !localTitle.isNullOrBlank())

        // Publicar estado local hacia el backend/TV SOLO si hay una pista musical real (nunca videos de ejercicio)
        if (publishToRemote && hasLocalRealTrack && !localTitle.isNullOrBlank() && TvCastManager.isTvConnected.value) {
            val sig = "$localPlaying|$localTitle|$localArtist|$localApp|${localArtwork != null}|$localArtUri"
            val now = System.currentTimeMillis()
            val shouldPublish = sig != lastPublishedSignature || (localPlaying && now - lastPublishedAtMs > 10_000L)
            if (shouldPublish) {
                lastPublishedSignature = sig
                lastPublishedAtMs = now
                TvCastManager.publishMediaState(
                    appCtx,
                    TvMediaNowPlayingPayload(
                        origin = "mobile",
                        isPlaying = localPlaying,
                        title = localTitle,
                        artist = localArtist,
                        sourceAppName = localApp ?: "Celular",
                        artworkBase64 = encodeArtworkToBase64(localArtwork),
                        artworkUrl = localArtUri,
                        updatedAt = now
                    )
                )
            }
        }

        // Mezclar estado local vs estado sincronizado desde el servidor/TV (evitando estados obsoletos al pausar)
        val remote = remoteMediaState
        val remoteHasTrack = remote != null && (remote.isPlaying || !remote.title.isNullOrBlank())
        val useRemote = remote != null && remoteHasTrack && !(hasLocalRealTrack && localPlaying) && (
            (remote.origin == "tv" && (remote.isPlaying || !hasLocalRealTrack)) ||
            (remote.origin == "mobile" && !hasLocalRealTrack && remote.isPlaying)
        )

        if (useRemote && remote != null) {
            _state.value = _state.value.copy(
                isPlaying = remote.isPlaying,
                title = remote.title,
                artist = remote.artist,
                sourceAppName = remote.sourceAppName ?: if (remote.origin == "tv") "Android TV" else "Celular",
                artwork = decodeArtworkBase64(remote.artworkBase64),
                artworkUrl = remote.artworkUrl,
                activeOrigin = remote.origin,
                hasNotificationAccess = hasAccess
            )
        } else {
            val serverEnrichedArtUrl = remoteMediaState
                ?.takeIf { it.origin == "mobile" && it.title == localTitle }
                ?.artworkUrl
            _state.value = _state.value.copy(
                isPlaying = localPlaying,
                title = localTitle,
                artist = localArtist,
                sourceAppName = localApp,
                sourcePackageName = localPkg,
                artwork = localArtwork,
                artworkUrl = localArtUri ?: serverEnrichedArtUrl,
                activeOrigin = "mobile",
                hasNotificationAccess = hasAccess
            )
        }
    }

    private fun dispatchMediaKey(context: Context, keyCode: Int) {
        val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun sendMediaButtonToController(controller: MediaController, keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        val up = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return down || up
    }

    /** Ejecuta una acción directamente en el teléfono (usado también cuando la TV envía comando remoto) */
    fun executeLocalAction(context: Context, action: String) {
        val controller = getActiveController(context)
        val isRemotePlayback = controller?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        when (action.uppercase()) {
            "PLAY_PAUSE" -> {
                if (controller != null) {
                    val pb = controller.playbackState
                    val actions = pb?.actions ?: 0L
                    when {
                        pb?.state == PlaybackState.STATE_PLAYING && (actions and PlaybackState.ACTION_PAUSE) != 0L -> {
                            controller.transportControls.pause()
                        }
                        pb?.state != PlaybackState.STATE_PLAYING && pb?.state != PlaybackState.STATE_NONE &&
                            (actions and PlaybackState.ACTION_PLAY) != 0L -> {
                            controller.transportControls.play()
                        }
                        else -> {
                            if (!sendMediaButtonToController(controller, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                                if (pb?.state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
                                else controller.transportControls.play()
                            }
                        }
                    }
                } else {
                    dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
            "NEXT" -> {
                if (controller != null) controller.transportControls.skipToNext()
                else dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            }
            "PREVIOUS" -> {
                if (controller != null) controller.transportControls.skipToPrevious()
                else dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            "VOLUME_UP" -> {
                if (controller != null && isRemotePlayback && controller.playbackInfo?.volumeControl != 0) {
                    controller.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                } else {
                    val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                }
            }
            "VOLUME_DOWN" -> {
                if (controller != null && isRemotePlayback && controller.playbackInfo?.volumeControl != 0) {
                    controller.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                } else {
                    val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
            }
        }
        refreshState(context, publishToRemote = TvCastManager.isTvConnected.value)
    }

    fun togglePlayPause(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "PLAY_PAUSE")
            _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            return
        }
        executeLocalAction(context, "PLAY_PAUSE")
    }

    fun skipNext(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "NEXT")
            return
        }
        executeLocalAction(context, "NEXT")
    }

    fun skipPrevious(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "PREVIOUS")
            return
        }
        executeLocalAction(context, "PREVIOUS")
    }

    fun adjustVolume(context: Context, raise: Boolean) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
            return
        }
        executeLocalAction(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
    }

    fun getMusicApps(context: Context): List<MusicAppOption> {
        val pm = context.packageManager
        return knownApps.map { (id, name, pair) ->
            val (pkg, webUrl) = pair
            val installed = pm.getLaunchIntentForPackage(pkg) != null
            MusicAppOption(
                id = id,
                displayName = name,
                packageName = pkg,
                webFallbackUrl = webUrl,
                isInstalled = installed
            )
        }.sortedByDescending { it.isInstalled }
    }

    /**
     * Abre directamente la app de música que está reproduciendo (o la primera instalada)
     * manteniendo viva Kynectia mediante Foreground Service + modo Picture-in-Picture (PiP).
     */
    fun openActiveMusicAppWithoutClosing(context: Context): Boolean {
        val pm = context.packageManager
        val current = _state.value

        val candidatePkg = buildList {
            current.sourcePackageName?.takeIf { it.isNotBlank() }?.let { add(it) }
            val appName = current.sourceAppName.orEmpty()
            when {
                appName.contains("spotify", true) -> add("com.spotify.music")
                appName.contains("youtube", true) -> add("com.google.android.apps.youtube.music")
                appName.contains("apple", true) -> add("com.apple.android.music")
                appName.contains("amazon", true) -> add("com.amazon.mp3")
                appName.contains("deezer", true) -> add("deezer.android.app")
                appName.contains("tidal", true) -> add("com.aspiro.tidal")
                appName.contains("soundcloud", true) -> add("com.soundcloud.android")
            }
            knownApps.forEach { (_, _, pair) -> add(pair.first) }
        }.distinct().firstOrNull { pkg -> pm.getLaunchIntentForPackage(pkg) != null }

        if (candidatePkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(candidatePkg)
            if (launchIntent != null) {
                WorkoutKeepAliveService.start(context)
                WorkoutKeepAliveService.requestPipOnLeave()
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }

    fun launchMusicApp(context: Context, option: MusicAppOption): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(option.packageName)
            if (launchIntent != null) {
                WorkoutKeepAliveService.start(context)
                WorkoutKeepAliveService.requestPipOnLeave()
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true
            } else {
                val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${option.packageName}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(marketIntent) }.onFailure {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(option.webFallbackUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(webIntent)
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
