package com.kynectia.tv.music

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
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvCommandRequest
import com.kynectia.tv.data.TvMediaNowPlayingPayload
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

enum class TvMusicControlTarget(val label: String) {
    AUTO("Auto"),
    TV("Esta TV"),
    MOBILE("Celular")
}

data class TvMusicAppOption(
    val id: String,
    val displayName: String,
    val candidatePackages: List<String>,
    val installedPackage: String?
)

data class TvMusicPlaybackState(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val sourceAppName: String? = null,
    val sourcePackageName: String? = null,
    val artwork: Bitmap? = null,
    val artworkUrl: String? = null,
    val activeOrigin: String = "tv", // "tv" o "mobile"
    val hasNotificationAccess: Boolean = false,
    val hasLocalSession: Boolean = false
)

/**
 * Controlador universal de música en Android TV con sincronización bidireccional
 * de carátula, título, artista y controles con el celular vinculado.
 */
object TvMusicControlManager {
    private val _state = MutableStateFlow(TvMusicPlaybackState())
    val state: StateFlow<TvMusicPlaybackState> = _state.asStateFlow()

    private val _controlTarget = MutableStateFlow(TvMusicControlTarget.AUTO)
    val controlTarget: StateFlow<TvMusicControlTarget> = _controlTarget.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var remoteMobileMedia: TvMediaNowPlayingPayload? = null
    @Volatile
    private var cachedRemoteBase64Hash: Int = 0
    @Volatile
    private var cachedRemoteBitmap: Bitmap? = null

    @Volatile
    private var lastPublishedSignature: String = ""
    @Volatile
    private var lastPublishedAtMs: Long = 0L

    private val knownTvApps = listOf(
        Triple("spotify", "Spotify", listOf("com.spotify.tv.android", "com.spotify.music")),
        Triple("yt_music", "YouTube Music", listOf("com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music", "com.google.android.youtube.tv")),
        Triple("apple_music", "Apple Music", listOf("com.apple.android.music")),
        Triple("amazon_music", "Amazon Music", listOf("com.amazon.music.tv", "com.amazon.mp3")),
        Triple("deezer", "Deezer", listOf("deezer.android.tv", "deezer.android.app")),
        Triple("tidal", "TIDAL", listOf("com.aspiro.tidal")),
        Triple("local_audio", "Audio TV", listOf("com.tcl.audioplayer"))
    )

    fun setControlTarget(target: TvMusicControlTarget) {
        _controlTarget.value = target
    }

    fun isControllingMobileNow(): Boolean {
        val paired = TvSessionStorage.getSession()?.isPaired == true && !TvTrainingRepository.isLocalOnlyMode.value
        if (!paired) return false
        return when (_controlTarget.value) {
            TvMusicControlTarget.TV -> false
            TvMusicControlTarget.MOBILE -> true
            TvMusicControlTarget.AUTO -> {
                val s = _state.value
                s.activeOrigin == "mobile" && !s.hasLocalSession
            }
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {}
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

    private fun hasListenerPermission(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            val expected = ComponentName(context, TvMusicListenerService::class.java).flattenToString()
            flat.contains(expected) || flat.contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    private fun getActiveController(context: Context): MediaController? {
        if (!hasListenerPermission(context)) return null
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return null
            val component = ComponentName(context, TvMusicListenerService::class.java)
            val controllers = msm.getActiveSessions(component)
                .filter { it.packageName != context.packageName }
            controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull()
        } catch (_: Exception) {
            null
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
        remoteMobileMedia = remote
        val cur = _state.value
        val hasPayload = remote.isPlaying || !remote.title.isNullOrBlank()
        if (remote.origin == "mobile") {
            val localPlaying = cur.activeOrigin == "tv" && cur.isPlaying
            if (!localPlaying || remote.isPlaying) {
                _state.value = cur.copy(
                    isPlaying = remote.isPlaying,
                    title = remote.title,
                    artist = remote.artist,
                    sourceAppName = remote.sourceAppName ?: "Celular",
                    artwork = decodeArtworkBase64(remote.artworkBase64),
                    artworkUrl = remote.artworkUrl,
                    activeOrigin = "mobile"
                )
            }
        } else if (remote.origin == "tv" && hasPayload) {
            _state.value = cur.copy(
                isPlaying = remote.isPlaying || cur.isPlaying,
                title = remote.title ?: cur.title,
                artist = remote.artist ?: cur.artist,
                sourceAppName = remote.sourceAppName ?: cur.sourceAppName ?: "Android TV",
                artwork = decodeArtworkBase64(remote.artworkBase64) ?: cur.artwork,
                artworkUrl = remote.artworkUrl ?: cur.artworkUrl,
                activeOrigin = "tv"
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

    fun refreshState(context: Context, publishToServer: Boolean = true) {
        val appCtx = context.applicationContext
        val hasAccess = hasListenerPermission(appCtx)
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
            localPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            localApp = when {
                controller.packageName.contains("spotify", true) -> "Spotify"
                controller.packageName.contains("youtube", true) -> "YouTube Music"
                controller.packageName.contains("apple", true) -> "Apple Music"
                controller.packageName.contains("amazon", true) -> "Amazon Music"
                controller.packageName.contains("deezer", true) -> "Deezer"
                controller.packageName.contains("tidal", true) -> "TIDAL"
                else -> "Música TV"
            }
        }

        val hasLocalRealTrack = controller != null && (localPlaying || !localTitle.isNullOrBlank())

        // Publicar al backend SOLO cuando hay una app musical real en la TV (nunca videos de ejercicio)
        val savedSession = TvSessionStorage.getSession()
        if (publishToServer &&
            hasLocalRealTrack && !localTitle.isNullOrBlank() &&
            !TvTrainingRepository.isLocalOnlyMode.value &&
            savedSession != null && savedSession.isPaired && savedSession.sessionId.isNotBlank()
        ) {
            val sig = "$localPlaying|$localTitle|$localArtist|$localApp|${localArtwork != null}|$localArtUri"
            val now = System.currentTimeMillis()
            val shouldPublish = sig != lastPublishedSignature || (localPlaying && now - lastPublishedAtMs > 10_000L)
            if (shouldPublish) {
                lastPublishedSignature = sig
                lastPublishedAtMs = now
                val sessionId = savedSession.sessionId
                val payload = TvMediaNowPlayingPayload(
                    origin = "tv",
                    isPlaying = localPlaying,
                    title = localTitle,
                    artist = localArtist,
                    sourceAppName = localApp ?: "Android TV",
                    artworkBase64 = encodeArtworkToBase64(localArtwork),
                    artworkUrl = localArtUri,
                    updatedAt = now
                )
                scope.launch {
                    try {
                        val res = TvApiClient.getService().publishMediaState(sessionId, payload)
                        if (res.success && res.data != null) {
                            applyRemoteMediaState(res.data)
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        // Mezclar pista local de TV vs pista sincronizada desde el servidor/celular
        // Evitar alternar con estados remotos obsoletos cuando se pausa la pista local de TV
        val remote = remoteMobileMedia
        val remoteHasTrack = remote != null && (remote.isPlaying || !remote.title.isNullOrBlank())
        val forceTv = _controlTarget.value == TvMusicControlTarget.TV
        val useRemote = !forceTv && remote != null && remoteHasTrack && !(hasLocalRealTrack && localPlaying) && (
            (remote.origin == "mobile" && (remote.isPlaying || !hasLocalRealTrack)) ||
            (remote.origin == "tv" && !hasLocalRealTrack)
        )

        if (useRemote) {
            _state.value = _state.value.copy(
                isPlaying = remote.isPlaying,
                title = remote.title,
                artist = remote.artist,
                sourceAppName = remote.sourceAppName ?: if (remote.origin == "mobile") "Celular" else "Android TV",
                artwork = decodeArtworkBase64(remote.artworkBase64),
                artworkUrl = remote.artworkUrl,
                activeOrigin = remote.origin,
                hasNotificationAccess = hasAccess,
                hasLocalSession = hasLocalRealTrack
            )
        } else {
            val serverEnrichedArtUrl = remoteMobileMedia
                ?.takeIf { it.origin == "tv" && it.title == localTitle }
                ?.artworkUrl
            _state.value = _state.value.copy(
                isPlaying = localPlaying,
                title = localTitle,
                artist = localArtist,
                sourceAppName = localApp,
                sourcePackageName = localPkg,
                artwork = localArtwork,
                artworkUrl = localArtUri ?: serverEnrichedArtUrl,
                activeOrigin = "tv",
                hasNotificationAccess = hasAccess,
                hasLocalSession = hasLocalRealTrack
            )
        }
    }

    private fun dispatchKey(context: Context, keyCode: Int) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun sendCommandToMobile(command: String) {
        val session = TvSessionStorage.getSession() ?: return
        if (!session.isPaired || session.sessionId.isBlank() || TvTrainingRepository.isLocalOnlyMode.value) return
        scope.launch {
            try {
                TvApiClient.getService().sendRemoteCommand(
                    TvCommandRequest(sessionId = session.sessionId, command = command)
                )
            } catch (_: Exception) {}
        }
    }

    /** Ejecuta una acción directamente en la TV (usado también cuando el celular envía comando remoto a la TV) */
    fun executeAction(context: Context, action: String) {
        when (action.uppercase()) {
            "PLAY_PAUSE" -> {
                val controller = getActiveController(context)
                if (controller != null) {
                    if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        controller.transportControls.pause()
                    } else {
                        controller.transportControls.play()
                    }
                } else {
                    dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
            "NEXT" -> {
                val controller = getActiveController(context)
                if (controller != null) controller.transportControls.skipToNext()
                else dispatchKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            }
            "PREVIOUS" -> {
                val controller = getActiveController(context)
                if (controller != null) controller.transportControls.skipToPrevious()
                else dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            "VOLUME_UP" -> {
                val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            "VOLUME_DOWN" -> {
                val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
        }
        refreshState(context)
        scope.launch {
            delay(350)
            refreshState(context, publishToServer = true)
        }
    }

    fun togglePlayPause(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_PLAY_PAUSE")
            _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            return
        }
        executeAction(context, "PLAY_PAUSE")
    }

    fun skipNext(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_NEXT")
            return
        }
        executeAction(context, "NEXT")
    }

    fun skipPrevious(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_PREVIOUS")
            return
        }
        executeAction(context, "PREVIOUS")
    }

    fun adjustVolume(context: Context, raise: Boolean) {
        if (isControllingMobileNow()) {
            sendCommandToMobile(if (raise) "MEDIA_VOLUME_UP" else "MEDIA_VOLUME_DOWN")
            return
        }
        executeAction(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
    }

    fun getMusicApps(context: Context): List<TvMusicAppOption> {
        val pm = context.packageManager
        return knownTvApps.map { (id, name, pkgs) ->
            val foundPkg = pkgs.firstOrNull { pkg ->
                pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
            }
            TvMusicAppOption(
                id = id,
                displayName = name,
                candidatePackages = pkgs,
                installedPackage = foundPkg
            )
        }.sortedByDescending { it.installedPackage != null }
    }

    /**
     * Abre la app musical activa en la TV (Spotify TV, YouTube Music TV, etc.) iniciando
     * antes TvKeepAliveService para que Android TV no cierre Kynectia TV en segundo plano.
     */
    fun openActiveMusicAppWithoutClosing(context: Context): Boolean {
        val pm = context.packageManager
        val current = _state.value

        val candidatePackages = buildList {
            current.sourcePackageName?.takeIf { it.isNotBlank() }?.let { add(it) }
            val appName = current.sourceAppName.orEmpty()
            when {
                appName.contains("spotify", true) -> {
                    add("com.spotify.tv.android")
                    add("com.spotify.music")
                }
                appName.contains("youtube", true) -> {
                    add("com.google.android.youtube.tvmusic")
                    add("com.google.android.apps.youtube.music")
                    add("com.google.android.youtube.tv")
                }
                appName.contains("apple", true) -> add("com.apple.android.music")
                appName.contains("amazon", true) -> {
                    add("com.amazon.music.tv")
                    add("com.amazon.mp3")
                }
                appName.contains("deezer", true) -> {
                    add("deezer.android.tv")
                    add("deezer.android.app")
                }
                appName.contains("tidal", true) -> add("com.aspiro.tidal")
            }
            knownTvApps.forEach { (_, _, pkgs) -> addAll(pkgs) }
        }.distinct()

        val foundPkg = candidatePackages.firstOrNull { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
        } ?: return false

        val intent = pm.getLeanbackLaunchIntentForPackage(foundPkg)
            ?: pm.getLaunchIntentForPackage(foundPkg)
            ?: return false

        TvKeepAliveService.start(context)
        setControlTarget(TvMusicControlTarget.TV)
        // Reducir RAM antes de lanzar Spotify/YouTube Music para evitar que la TV cierre Kynectia
        try {
            coil.Coil.imageLoader(context.applicationContext).memoryCache?.clear()
        } catch (_: Exception) {}
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchApp(context: Context, option: TvMusicAppOption): Boolean {
        val pkg = option.installedPackage ?: return false
        return try {
            val pm = context.packageManager
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                TvKeepAliveService.start(context)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } else false
        } catch (_: Exception) {
            false
        }
    }
}
